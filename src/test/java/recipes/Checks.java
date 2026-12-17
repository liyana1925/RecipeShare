package recipes;

import java.sql.*;
import java.util.*;
import com.google.gson.*;
import static recipes.Database.*;

/** Run against a new in-memory database. No access to the user's data directory. */
public final class Checks {
    private static int checks;
    private static void check(boolean ok,String label) {
        if(!ok) throw new AssertionError(label);
        System.out.println("PASS "+(++checks)+"  "+label);
    }
    private static JsonObject json(String body) { return JsonParser.parseString(body).getAsJsonObject(); }
    private static int count(Connection c,String table,String clause) throws SQLException {
        return ((Number)query(c,"SELECT COUNT(*) AS n FROM "+table+" WHERE "+clause).get(0).get("n")).intValue();
    }
    private static void rejects(Connection c,Kitchen k,String action,JsonObject data,int status,String title) throws Exception {
        Savepoint point=c.setSavepoint();
        try { k.handle(action,data); throw new AssertionError("Accepted "+title); }
        catch(Kitchen.Problem e) { c.rollback(point); check(e.status==status,title); }
    }
    private static void rejectsSql(Connection c,String sql,String title) throws SQLException {
        Savepoint point=c.setSavepoint();
        try { update(c,sql); throw new AssertionError("Accepted "+title); }
        catch(SQLException e) { c.rollback(point); check(e.getSQLState().startsWith("23"),title); }
    }
    public static void main(String[] args) throws Exception {
        Database db=new Database("jdbc:h2:mem:checks;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1","sa","");
        run(db);
    }
    static void run(Database db) throws Exception {
        db.initialize();
        db.initialize();
        try(Connection c=db.open()) {
            c.setAutoCommit(false);
            System.out.println(c.getMetaData().getDatabaseProductName()+" "+c.getMetaData().getDatabaseProductVersion());
            var guest=new Kitchen(c,0);
            var author=new Kitchen(c,1);
            var other=new Kitchen(c,2);
            check(count(c,"recipe","1=1")==7 && count(c,"recipe_ingredient","1=1")==34 &&
                  count(c,"rating","1=1")==12,"Seed data and safe restart");
            check(author.authenticate(json("{'email':'AHMAD.KHALIL@example.test','password':'SumacDemo26!'}"),false)==1,"Demo login");
            var result=(Map<?,?>)guest.handle("browse",json("{'search':'chicken','category':1,'difficulty':'Hard','sort':'rating'}"));
            check(((List<?>)result.get("recipes")).size()==1,"Combined search");
            var metrics=(Map<?,?>)guest.handle("reports",json("{}"));
            var popular=(List<?>)metrics.get("ingredients");
            check(((Map<?,?>)popular.get(0)).get("ingredient_name").equals("Onion"),"Shared ingredient report");
            rejects(c,guest,"rate",json("{'id':7,'stars':4}"),401,"Anonymous rating blocked");
            rejects(c,other,"delete",json("{'id':1}"),403,"Non-owner deletion blocked");
            var recipe=json("""
                {"name":"Test recipe","category":"New test category","difficulty":"Easy","minutes":15,
                 "steps":"Mix gently.","items":[{"name":"Rice","quantity":0.75,"unit":"cup"}]}
                """);
            var saved=(Map<?,?>)author.handle("save",recipe);
            int id=(int)saved.get("id");
            recipe.addProperty("id",id);
            recipe.addProperty("name","Updated");
            rejects(c,other,"save",recipe,403,"Non-owner edit blocked");
            author.handle("save",recipe);
            check(count(c,"recipe","recipe_id="+id+" AND recipe_name='Updated'")==1,"Author update");
            recipe.addProperty("name","Should roll back");
            var items=recipe.getAsJsonArray("items");
            items.add(json("{'name':'rice','quantity':1,'unit':'cup'}"));
            rejects(c,author,"save",recipe,400,"Duplicate ingredient blocked");
            check(count(c,"recipe","recipe_id="+id+" AND recipe_name='Updated'")==1 &&
                  count(c,"recipe_ingredient","recipe_id="+id)==1,"Recipe and links survive failed edit");
            items.remove(1);
            items.remove(0);
            rejects(c,author,"save",recipe,400,"Ingredient required");
            var rating=json("{'id':7,'stars':5}");
            other.handle("rate",rating);
            rating.addProperty("stars",3);
            other.handle("rate",rating);
            check(count(c,"rating","recipe_id=7")==1 && count(c,"recipe_summary","recipe_id=7 AND avg_stars=3")==1,"Edit recalculates average without duplicate");
            other.handle("unrate",rating);
            check(count(c,"recipe_summary","recipe_id=7 AND avg_stars IS NULL AND rating_count=0")==1,"Unrated recipe retained");
            rating.addProperty("id",id);
            other.handle("rate",rating);
            author.handle("delete",rating);
            check(count(c,"rating","recipe_id="+id)==0 && count(c,"recipe_ingredient","recipe_id="+id)==0 &&
                  count(c,"ingredient","ingredient_name='Rice'")==1,"Delete cascades to children and preserves shared ingredients");
            rejectsSql(c,"DELETE FROM category WHERE category_id=1","Category in use protected");
            rejectsSql(c,"INSERT INTO rating(user_id,recipe_id,stars) VALUES(2,1,5)","Unique user and recipe");
            rejectsSql(c,"INSERT INTO rating(user_id,recipe_id,stars) VALUES(1,7,6)","Stars checked");
            rejectsSql(c,"UPDATE recipe_ingredient SET quantity=0 WHERE recipe_id=1","Quantity checked");
            rejectsSql(c,"UPDATE recipe SET cooking_time_minutes=0 WHERE recipe_id=1","Time checked");
            rejectsSql(c,"UPDATE recipe SET category_id=99999 WHERE recipe_id=1","Missing category rejected");
            rejectsSql(c,"UPDATE recipe SET difficulty_level='Extreme' WHERE recipe_id=1","Difficulty checked");
            c.rollback();
            System.out.println("All "+checks+" checks passed.");
        }
    }
}
