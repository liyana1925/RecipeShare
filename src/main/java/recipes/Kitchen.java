package recipes;

import com.google.gson.*;
import java.math.BigDecimal;
import java.sql.*;
import java.util.*;
import static recipes.Database.*;

/** Domain operations for a single request. The user ID comes from the server session. */
final class Kitchen {
    private final Connection c;
    private final int user;

    Kitchen(Connection c,int user) { this.c=c; this.user=user; }

    static final class Problem extends RuntimeException {
        final int status;
        Problem(int status,String message) { super(message); this.status=status; }
    }
    private static Problem invalid(String msg) { return new Problem(400,msg); }

    private static String text(JsonObject in,String key,int limit) {
        if(!in.has(key) || !in.get(key).isJsonPrimitive()) throw invalid("Please enter "+key+".");
        String v=in.get(key).getAsString().strip();
        if(v.isEmpty() || v.length()>limit || v.indexOf(0)>=0) throw invalid("Check "+key+" (1–"+limit+" characters).");
        return v;
    }
    private static int number(JsonObject in,String key) {
        try {
            int v=Integer.parseInt(text(in,key,10));
            if(v>0) return v;
        } catch(NumberFormatException ignored) {}
        throw invalid("Enter a positive whole number for "+key+".");
    }

    int authenticate(JsonObject in,boolean register) throws Exception {
        String email=text(in,"email",150).toLowerCase(Locale.ROOT);
        if(!email.matches("[^\\s@]+@[^\\s@.]+(?:\\.[^\\s@.]+)+")) throw invalid("Enter a valid email address.");
        String password=in.has("password") ? in.get("password").getAsString() : "";
        if(password.length()<8 || password.length()>128 || password.isBlank())
            throw invalid("Use 8–128 characters for your password.");
        if(register) {
            return insert(c,"INSERT INTO users(full_name,email,password_hash) VALUES(?,?,?)",
                    "user_id",text(in,"name",100),email,Passwords.hash(password));
        }
        var found=query(c,"SELECT user_id, password_hash FROM users WHERE email=?",email);
        if(found.isEmpty() || !Passwords.matches(password,(String)found.get(0).get("password_hash")))
            throw new Problem(401,"Check your email and password.");
        return (int)found.get(0).get("user_id");
    }

    Object handle(String action,JsonObject in) throws Exception {
        if(action.equals("browse")) return browse(in);
        if(action.equals("detail")) return detail(number(in,"id"));
        if(action.equals("reports")) return reports();
        if(user==0) throw new Problem(401,"Sign in to continue.");
        switch(action) {
            case "save": return Map.of("id",save(in));
            case "delete":
                if(update(c,"DELETE FROM recipe WHERE recipe_id=? AND user_id=?",number(in,"id"),user)!=1)
                    throw new Problem(403,"Only the recipe author can delete this recipe.");
                break;
            case "rate":
                int id=number(in,"id"), stars=number(in,"stars");
                if(stars>5) throw invalid("Choose 1 to 5 stars.");
                if(update(c,"UPDATE rating SET stars=?,rated_at=CURRENT_TIMESTAMP WHERE user_id=? AND recipe_id=?",stars,user,id)==0)
                    update(c,"INSERT INTO rating(user_id,recipe_id,stars) VALUES(?,?,?)",user,id,stars);
                break;
            case "unrate":
                update(c,"DELETE FROM rating WHERE user_id=? AND recipe_id=?",user,number(in,"id"));
                break;
            default: throw new Problem(404,"Unknown request.");
        }
        return Map.of("ok",true);
    }

    private Object browse(JsonObject in) throws SQLException {
        var sql=new StringBuilder("SELECT * FROM recipe_summary s WHERE 1=1");
        var args=new ArrayList<Object>();
        if(in.has("search")) {
            String pattern="%"+text(in,"search",120).toLowerCase(Locale.ROOT)
                    .replace("!","!!").replace("%","!%").replace("_","!_")+"%";
            sql.append("""
                 AND (LOWER(recipe_name) LIKE ? ESCAPE '!' OR EXISTS
                 (SELECT 1 FROM recipe_ingredient ri JOIN ingredient i ON i.ingredient_id=ri.ingredient_id
                  WHERE ri.recipe_id=s.recipe_id AND LOWER(ingredient_name) LIKE ? ESCAPE '!'))
                """);
            args.add(pattern); args.add(pattern);
        }
        if(in.has("category")) { sql.append(" AND category_id=?"); args.add(number(in,"category")); }
        if(in.has("difficulty")) { sql.append(" AND difficulty_level=?"); args.add(text(in,"difficulty",10)); }
        if(in.has("mine")) { sql.append(" AND user_id=?"); args.add(user); }
        String order=in.has("sort")?text(in,"sort",12):"latest";
        sql.append(switch(order) {
            case "rating" -> " ORDER BY avg_stars DESC NULLS LAST, rating_count DESC, recipe_name";
            case "fast" -> " ORDER BY cooking_time_minutes, recipe_name";
            case "name" -> " ORDER BY recipe_name";
            default -> " ORDER BY created_at DESC, recipe_id DESC";
        });
        var people=query(c,"SELECT user_id,full_name FROM users WHERE user_id=?",user);
        return Map.of("people",people,"recipes",query(c,sql.toString(),args.toArray()),
                "categories",query(c,"SELECT * FROM category ORDER BY category_name"),
                "ingredients",query(c,"SELECT * FROM ingredient ORDER BY ingredient_name"));
    }

    private Object detail(int id) throws SQLException {
        var result=query(c,"""
            SELECT s.*, r.preparation_steps, v.stars AS my_stars
            FROM recipe_summary s JOIN recipe r ON r.recipe_id=s.recipe_id
            LEFT JOIN rating v ON v.recipe_id=s.recipe_id AND v.user_id=?
            WHERE s.recipe_id=?
            """,user,id);
        if(result.isEmpty()) throw new Problem(404,"This recipe is no longer available.");
        var recipe=result.get(0);
        recipe.put("items",query(c,"""
            SELECT i.ingredient_name AS name, l.quantity, l.unit
            FROM recipe_ingredient l JOIN ingredient i ON i.ingredient_id=l.ingredient_id
            WHERE l.recipe_id=? ORDER BY i.ingredient_name
            """,id));
        return recipe;
    }

    // Both identifiers are fixed by code. Only the value comes from the form.
    private int lookup(boolean category,String name) throws SQLException {
        String table=category?"category":"ingredient";
        String key=table+"_id", column=table+"_name";
        var matches=query(c,"SELECT "+key+" FROM "+table+" WHERE LOWER("+column+")=LOWER(?)",name);
        if(!matches.isEmpty()) return (int)matches.get(0).get(key);
        return insert(c,"INSERT INTO "+table+"("+column+") VALUES(?)",key,name);
    }

    private int save(JsonObject in) throws SQLException {
        String name=text(in,"name",120), steps=text(in,"steps",12000), level=text(in,"difficulty",10);
        int minutes=number(in,"minutes");
        if(!Set.of("Easy","Medium","Hard").contains(level)) throw invalid("Choose a difficulty level.");
        if(!in.has("items") || !in.get("items").isJsonArray() || in.getAsJsonArray("items").isEmpty())
            throw invalid("Add at least one ingredient.");
        int category=lookup(true,text(in,"category",50)), id;
        if(in.has("id")) {
            id=number(in,"id");
            int changed=update(c,"""
                UPDATE recipe SET category_id=?, recipe_name=?, preparation_steps=?,
                cooking_time_minutes=?, difficulty_level=? WHERE recipe_id=? AND user_id=?
                """,category,name,steps,minutes,level,id,user);
            if(changed!=1) throw new Problem(403,"Only the recipe author can edit this recipe.");
            update(c,"DELETE FROM recipe_ingredient WHERE recipe_id=?",id);
        } else {
            id=insert(c,"""
                INSERT INTO recipe(user_id,category_id,recipe_name,preparation_steps,cooking_time_minutes,difficulty_level)
                VALUES(?,?,?,?,?,?)
                ""","recipe_id",user,category,name,steps,minutes,level);
        }
        var used=new HashSet<Integer>();
        for(JsonElement value:in.getAsJsonArray("items")) {
            JsonObject item=value.getAsJsonObject();
            int ingredient=lookup(false,text(item,"name",80));
            if(!used.add(ingredient)) throw invalid("Combine duplicate ingredients into one row.");
            String quantity=text(item,"quantity",12);
            if(!quantity.matches("[0-9]{1,6}(\\.[0-9]{1,2})?") || new BigDecimal(quantity).signum()<=0)
                throw invalid("Use quantities from 0.01 to 999999.99 with up to two decimals.");
            update(c,"INSERT INTO recipe_ingredient(recipe_id,ingredient_id,quantity,unit) VALUES(?,?,?,?)",
                    id,ingredient,new BigDecimal(quantity),text(item,"unit",20));
        }
        return id;
    }

    private Object reports() throws SQLException {
        return Map.of("categories",query(c,"""
            SELECT category_name, COUNT(recipe_id) AS total,
                   ROUND(AVG(CAST(cooking_time_minutes AS DECIMAL(12,2))),1) AS minutes
            FROM category LEFT JOIN recipe USING(category_id)
            GROUP BY category.category_id,category_name ORDER BY total DESC, category_name
            """),"ingredients",query(c,"""
            SELECT ingredient_name, COUNT(*) AS total
            FROM ingredient JOIN recipe_ingredient USING(ingredient_id)
            GROUP BY ingredient.ingredient_id,ingredient_name HAVING COUNT(*)>1
            ORDER BY total DESC, ingredient_name
            """),"ranking",query(c,"""
            SELECT recipe_id,recipe_name,category_name,avg_stars,rating_count
            FROM recipe_summary ORDER BY avg_stars DESC NULLS LAST,rating_count DESC,recipe_name
            """));
    }
}
