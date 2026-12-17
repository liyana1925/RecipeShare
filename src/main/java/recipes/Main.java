package recipes;

import com.google.gson.*;
import com.sun.net.httpserver.*;
import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;
import java.util.concurrent.*;
import static recipes.Kitchen.Problem;

public final class Main {
    private static final Gson JSON=new GsonBuilder().serializeNulls().create();
    private static final Map<String,String> FILES=Map.of(
        "/","text/html; charset=utf-8", "/app.js","application/javascript; charset=utf-8",
        "/style.css","text/css; charset=utf-8","/dishes.png","image/png");
    private final Database db;
    private record Session(int user,long expires) {}
    private final Map<String,Session> sessions=new ConcurrentHashMap<>();
    Main(Database db) { this.db=db; }

    public static void main(String[] args) throws Exception {
        Database db=Database.local();
        // Keep the embedded database open between requests.
        Connection keeper=db.open();
        db.initialize();
        int port=Integer.parseInt(System.getenv().getOrDefault("RECIPE_PORT","8765"));
        var server=HttpServer.create(new InetSocketAddress("127.0.0.1",port),0);
        var pool=Executors.newFixedThreadPool(6);
        server.setExecutor(pool);
        server.createContext("/",new Main(db)::serve);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{
            server.stop(1);
            pool.shutdown();
            try { keeper.close(); } catch(SQLException ignored) {}
        }));
        server.start();
        String url="http://127.0.0.1:"+server.getAddress().getPort()+"/";
        System.out.println("RecipeShare is ready at "+url+"   (Ctrl+C to stop)");
        if(Arrays.asList(args).contains("--open")) {
            try { java.awt.Desktop.getDesktop().browse(URI.create(url)); }
            catch(Exception e) { System.out.println("Open the URL above in your browser."); }
        }
    }

    void serve(HttpExchange ex) throws IOException {
        try(ex) {
            var headers=ex.getResponseHeaders();
            headers.set("X-Content-Type-Options","nosniff");
            headers.set("Content-Security-Policy","default-src 'self'; style-src 'self' 'unsafe-inline'; frame-ancestors 'none'; base-uri 'none'");
            headers.set("Cache-Control","no-store");
            String path=ex.getRequestURI().getPath();
            try {
                if(!("127.0.0.1:"+ex.getLocalAddress().getPort()).equals(ex.getRequestHeaders().getFirst("Host")))
                    throw new Problem(403,"Use the local URL shown at startup.");
                if(ex.getRequestMethod().equals("GET") && FILES.containsKey(path)) {
                    if(path.equals("/dishes.png")) headers.set("Cache-Control","private, max-age=3600");
                    try(var in=Main.class.getResourceAsStream("/web"+(path.equals("/")?"/index.html":path))) {
                        send(ex,200,FILES.get(path),Objects.requireNonNull(in).readAllBytes());
                    }
                    return;
                }
                if(!path.startsWith("/api/") || !ex.getRequestMethod().equals("POST"))
                    throw new Problem(404,"Unknown route.");
                if(!"1".equals(ex.getRequestHeaders().getFirst("X-RecipeShare")))
                    throw new Problem(403,"Invalid request.");
                byte[] bytes=ex.getRequestBody().readNBytes(256001);
                if(bytes.length>256000) throw new Problem(413,"Recipe is too large.");
                var input=JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();
                json(ex,200,request(ex,path.substring(5),input));
            } catch(Problem e) {
                json(ex,e.status,Map.of("error",e.getMessage()));
            } catch(JsonParseException | IllegalStateException | UnsupportedOperationException e) {
                json(ex,400,Map.of("error","Check the submitted fields."));
            } catch(SQLException e) {
                String state=String.valueOf(e.getSQLState());
                if(state.equals("23505")) json(ex,409,Map.of("error","That entry already exists. Check the email or ingredient name."));
                else if(state.startsWith("23") || state.startsWith("22"))
                    json(ex,400,Map.of("error","Check the values and linked records."));
                else {
                    System.err.println("Database error "+state);
                    json(ex,500,Map.of("error","Database request failed."));
                }
            } catch(Exception e) {
                System.err.println(e.getClass().getSimpleName());
                json(ex,500,Map.of("error","Unable to complete this request."));
            }
        }
    }

    private Object request(HttpExchange ex,String action,JsonObject in) throws Exception {
        String token="";
        for(String cookie:ex.getRequestHeaders().getOrDefault("Cookie",List.of()))
            for(String part:cookie.split(";"))
                if(part.strip().startsWith("rs=")) token=part.strip().substring(3);
        long now=System.currentTimeMillis();
        sessions.values().removeIf(s->s.expires<=now);
        Session session=sessions.get(token);
        if(action.equals("logout")) {
            sessions.remove(token);
            ex.getResponseHeaders().set("Set-Cookie","rs=; Path=/; HttpOnly; SameSite=Strict; Max-Age=0");
            return Map.of("ok",true);
        }
        try(Connection c=db.open()) {
            c.setAutoCommit(false);
            var kitchen=new Kitchen(c,session==null?0:session.user);
            try {
                if(action.equals("login") || action.equals("register")) {
                    int uid=kitchen.authenticate(in,action.equals("register"));
                    c.commit();
                    sessions.remove(token);
                    String key=Base64.getUrlEncoder().withoutPadding().encodeToString(Passwords.random(32));
                    sessions.put(key,new Session(uid,now+28800000));
                    ex.getResponseHeaders().set("Set-Cookie","rs="+key+"; Path=/; HttpOnly; SameSite=Strict; Max-Age=28800");
                    return Map.of("ok",true);
                }
                Object response=kitchen.handle(action,in);
                c.commit();
                return response;
            } catch(Exception error) { c.rollback(); throw error; }
        }
    }

    private static void json(HttpExchange ex,int status,Object value) throws IOException {
        send(ex,status,"application/json; charset=utf-8",JSON.toJson(value).getBytes(StandardCharsets.UTF_8));
    }
    private static void send(HttpExchange ex,int status,String type,byte[] data) throws IOException {
        ex.getResponseHeaders().set("Content-Type",type);
        ex.sendResponseHeaders(status,data.length);
        ex.getResponseBody().write(data);
    }
}
