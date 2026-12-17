package recipes;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.sql.*;
import java.util.*;

/** Small JDBC helpers. All statements in a write operation share one transaction. */
final class Database {
    private final String url, user, password;
    Database(String url, String user, String password) {
        this.url=url;
        this.user=user;
        this.password=password;
    }

    static Database local() {
        var env=System.getenv();
        if(env.containsKey("RECIPE_DB_URL"))
            return new Database(env.get("RECIPE_DB_URL"),env.getOrDefault("RECIPE_DB_USER","postgres"),
                                env.getOrDefault("RECIPE_DB_PASSWORD",""));
        return new Database("jdbc:h2:./data/recipes;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_ON_EXIT=FALSE","sa","");
    }

    Connection open() throws SQLException { return DriverManager.getConnection(url,user,password); }

    // Never drop an existing schema. Fail clearly on a partial installation.
    void initialize() throws Exception {
        try(Connection c=open()) {
            boolean installed;
            try(ResultSet tables=c.getMetaData().getTables(null,c.getSchema(),"users",null)) {
                installed=tables.next();
            }
            if(!installed) {
                try(var stream=Database.class.getResourceAsStream("/database/RecipeShare.sql");
                    Statement st=c.createStatement()) {
                    String sql=new String(Objects.requireNonNull(stream).readAllBytes(), StandardCharsets.UTF_8);
                    c.setAutoCommit(false);
                    try {
                        // The packaged script contains simple statements and line comments only.
                        for(String part:sql.replaceAll("(?m)^--.*$", "").split(";"))
                            if(!part.isBlank()) st.execute(part);
                        c.commit();
                    } catch(SQLException e) { c.rollback(); throw e; }
                }
            }
            query(c,"SELECT * FROM recipe_summary WHERE 1=0");
        }
    }

    static List<Map<String,Object>> query(Connection c,String sql,Object... params) throws SQLException {
        var rows=new ArrayList<Map<String,Object>>();
        try(PreparedStatement s=c.prepareStatement(sql)) {
            bind(s,params);
            try(ResultSet rs=s.executeQuery()) {
                var meta=rs.getMetaData();
                while(rs.next()) {
                    var row=new LinkedHashMap<String,Object>();
                    for(int i=1;i<=meta.getColumnCount();i++) {
                        Object value=rs.getObject(i);
                        if(value instanceof Timestamp) value=value.toString();
                        row.put(meta.getColumnLabel(i).toLowerCase(Locale.ROOT),value);
                    }
                    rows.add(row);
                }
            }
        }
        return rows;
    }

    static int update(Connection c,String sql,Object... params) throws SQLException {
        try(PreparedStatement s=c.prepareStatement(sql)) {
            bind(s,params);
            return s.executeUpdate();
        }
    }
    static int insert(Connection c,String sql,String key,Object... params) throws SQLException {
        try(PreparedStatement s=c.prepareStatement(sql,new String[]{key})) {
            bind(s,params);
            s.executeUpdate();
            try(ResultSet keys=s.getGeneratedKeys()) {
                if(!keys.next()) throw new SQLException("Missing generated key");
                return keys.getInt(1);
            }
        }
    }
    private static void bind(PreparedStatement s,Object[] params) throws SQLException {
        for(int i=0;i<params.length;i++) s.setObject(i+1,params[i]);
    }
}
