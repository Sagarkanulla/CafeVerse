package cafe;

import java.security.*;
import java.sql.*;
import java.util.*;
import javax.crypto.SecretKeyFactory;
import javax.crypto.spec.PBEKeySpec;

final class Store {
    private static final int ROUNDS = 600000;
    private static final SecureRandom RANDOM = new SecureRandom();
    private final String url, user, password;

    Store() throws SQLException, ClassNotFoundException {
        var env = System.getenv();
        String external = env.get("CAFE_DB_URL");
        if (external == null) {
            Class.forName("org.h2.Driver");
            url = "jdbc:h2:file:" + System.getProperty("catalina.base") + "/data/cafe;DB_CLOSE_DELAY=10";
            user = "cafe";
            password = env.getOrDefault("CAFE_DB_PASSWORD", "");
        } else {
            Class.forName("com.mysql.cj.jdbc.Driver");
            url = external;
            user = Objects.requireNonNull(env.get("CAFE_DB_USER"));
            password = Objects.requireNonNull(env.get("CAFE_DB_PASSWORD"));
        }
        try (Connection db = connect(); Statement s = db.createStatement()) {
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS cafe_accounts (
                    email VARCHAR(254) PRIMARY KEY, display_name VARCHAR(80) NOT NULL,
                    salt VARBINARY(16) NOT NULL, digest VARBINARY(32) NOT NULL, rounds INT NOT NULL)
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS cafe_lines (
                    receipt CHAR(36) NOT NULL, email VARCHAR(254) NOT NULL,
                    item VARCHAR(80) NOT NULL, units INT NOT NULL, cents INT NOT NULL,
                    placed TIMESTAMP DEFAULT CURRENT_TIMESTAMP,
                    PRIMARY KEY(receipt, item), FOREIGN KEY(email) REFERENCES cafe_accounts(email))
                """);

            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS shops (
                  slug VARCHAR(64) PRIMARY KEY, title VARCHAR(80) NOT NULL, area VARCHAR(80) NOT NULL,
                  owner_email VARCHAR(254) UNIQUE, invite CHAR(36) UNIQUE, revision INT DEFAULT 0,
                  FOREIGN KEY(owner_email) REFERENCES cafe_accounts(email))
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS workers (
                  email VARCHAR(254) PRIMARY KEY, shop VARCHAR(64) NOT NULL,
                  FOREIGN KEY(shop) REFERENCES shops(slug), FOREIGN KEY(email) REFERENCES cafe_accounts(email))
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS products (
                  id VARCHAR(36) PRIMARY KEY, shop VARCHAR(64) NOT NULL, title VARCHAR(80) NOT NULL,
                  category VARCHAR(40) NOT NULL, details VARCHAR(300), price INT NOT NULL,
                  active BOOLEAN NOT NULL, photo MEDIUMBLOB, UNIQUE(shop,title),
                  FOREIGN KEY(shop) REFERENCES shops(slug))
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS tickets (
                  receipt CHAR(36) PRIMARY KEY, shop VARCHAR(64) NOT NULL, seat VARCHAR(32) NOT NULL,
                  stage VARCHAR(20) NOT NULL, FOREIGN KEY(shop) REFERENCES shops(slug))
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS branding (
                  shop VARCHAR(64) PRIMARY KEY, theme VARCHAR(15) DEFAULT 'chai', tagline VARCHAR(120) DEFAULT '',
                  tables_count INT DEFAULT 10, promo VARCHAR(20) DEFAULT '', percent_off INT DEFAULT 0,
                  verified BOOLEAN DEFAULT FALSE, FOREIGN KEY(shop) REFERENCES shops(slug))
                """);
            s.executeUpdate("""
                CREATE TABLE IF NOT EXISTS bills (
                  receipt CHAR(36) PRIMARY KEY, buyer VARCHAR(254) NOT NULL, gross BIGINT NOT NULL,
                  discount BIGINT NOT NULL, spent BIGINT NOT NULL, due BIGINT NOT NULL, paid_at TIMESTAMP NULL,
                  stars INT, feedback VARCHAR(400), FOREIGN KEY(receipt) REFERENCES tickets(receipt))
                """);
            s.executeUpdate("""
                INSERT INTO branding(shop) SELECT slug FROM shops WHERE slug NOT IN (SELECT shop FROM branding)
                """);
        }
    }

    private static PreparedStatement query(Connection db,String sql,Object... params) throws SQLException {
        var stmt = db.prepareStatement(sql);
        for (int i=0;i<params.length;i++) stmt.setObject(i+1,params[i]);
        return stmt;
    }

    private static int update(Connection db,String sql,Object... params) throws SQLException {
        try (var stmt = query(db,sql,params)) { return stmt.executeUpdate(); }
    }

    interface Transaction { void run(Connection db) throws SQLException; }

    private void transaction(Transaction work) throws SQLException {
        try (var db = connect()) {
            db.setAutoCommit(false);
            try { work.run(db); db.commit(); }
            catch (SQLException | RuntimeException e) { db.rollback(); throw e; }
        }
    }

    void demo(List<String[]> rows) throws SQLException {
        if (shops().containsKey("demo")) {
            try (var db=connect()) {
                update(db,"UPDATE shops SET title='CafeVerse' WHERE slug='demo' AND owner_email IS NULL AND title='Cafe Chat'");
            }
            return;
        }
        transaction(db -> {
            update(db,"INSERT INTO shops(slug,title,area) VALUES('demo','CafeVerse','Hyderabad · Demo')");
            update(db,"INSERT INTO branding(shop) VALUES('demo')");
            for (var row:rows) update(db,
                "INSERT INTO products(id,shop,title,category,details,price,active) VALUES(?,'demo',?,?,?,?,true)",
                row[0],row[1],row[0].startsWith("cake")?"Desserts":"Coffee",row[3],Integer.parseInt(row[2]));
        });
    }

    Map<String,Cafe.Shop> shops() throws SQLException {
        var shops = new LinkedHashMap<String,Cafe.Shop>();
        try (var db=connect(); var s=query(db,"SELECT slug,title,area,revision FROM shops ORDER BY title");
             var r=s.executeQuery()) {
            while (r.next()) shops.put(r.getString(1), new Cafe.Shop(r.getString(1),r.getString(2),r.getString(3),r.getInt(4)));
        }
        return shops;
    }

    Cafe.Access access(String email) throws SQLException {
        if (email!=null) try (var db=connect(); var s=query(db,
            "SELECT slug,'owner' FROM shops WHERE owner_email=? UNION ALL SELECT shop,'worker' FROM workers WHERE email=?",email,email);
            var r=s.executeQuery()) {
            if (r.next()) return new Cafe.Access(r.getString(1),r.getString(2));
        }
        return new Cafe.Access("","customer");
    }

    Map<String,String> team(String shop) throws SQLException {
        var result=new LinkedHashMap<String,String>();
        try (var db=connect(); var s=query(db,"SELECT w.email,a.display_name FROM workers w JOIN cafe_accounts a ON w.email=a.email WHERE w.shop=?",shop);
             var r=s.executeQuery()) {
            while (r.next()) result.put(r.getString(1),r.getString(2));
        }
        return result;
    }

    void teamAction(String shop,String invite,String remove) throws SQLException {
        try (var db=connect()) {
            if (remove.isEmpty()) update(db,"UPDATE shops SET invite=? WHERE slug=?",invite,shop);
            else update(db,"DELETE FROM workers WHERE shop=? AND email=?",shop,remove);
        }
    }

    Map<String,Cafe.Item> menu(String shop) throws SQLException {
        try (var db=connect()) { return menu(db,shop); }
    }

    private Map<String,Cafe.Item> menu(Connection db,String shop) throws SQLException {
        var result=new LinkedHashMap<String,Cafe.Item>();
        try (var s=query(db,"SELECT id,title,category,details,price,active,photo IS NOT NULL FROM products WHERE shop=? ORDER BY category,title",shop);
             var r=s.executeQuery()) {
            while (r.next()) result.put(r.getString(1),new Cafe.Item(r.getString(1),r.getString(2),r.getString(3),
                r.getString(4),r.getInt(5),r.getBoolean(6),r.getBoolean(7)));
        }
        return result;
    }

    byte[] photo(String shop,String id) throws SQLException {
        try (var db=connect(); var s=query(db,"SELECT photo FROM products WHERE shop=? AND id=?",shop,id);
             var r=s.executeQuery()) { return r.next()?r.getBytes(1):null; }
    }

    void product(String shop,Cafe.Item item,byte[] photo,boolean create) throws SQLException {
        transaction(db -> {
            update(db,"UPDATE shops SET revision=revision+1 WHERE slug=?",shop);
            if (create) update(db,"INSERT INTO products(shop,id,title,category,details,price,active,photo) VALUES(?,?,?,?,?,?,?,?)",
                shop,item.id(),item.name(),item.category(),item.details(),item.price(),item.active(),photo);
            else if (update(db,"UPDATE products SET title=?,category=?,details=?,price=?,active=?,photo=COALESCE(?,photo) WHERE shop=? AND id=?",
                item.name(),item.category(),item.details(),item.price(),item.active(),photo,shop,item.id())!=1)
                throw new IllegalArgumentException("Unknown menu item.");
        });
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    private static byte[] hash(String secret, byte[] salt, int rounds) throws GeneralSecurityException {
        var spec = new PBEKeySpec(secret.toCharArray(), salt, rounds, 256);
        try {
            return SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).getEncoded();
        } finally {
            spec.clearPassword();
        }
    }

    void register(String email, String name, String secret,String role,String slug,String title,String area,String code) throws SQLException, GeneralSecurityException {
        byte[] salt = new byte[16];
        RANDOM.nextBytes(salt);
        byte[] digest = hash(secret, salt, ROUNDS);
        transaction(db -> {
        try (var s = db.prepareStatement(
                "INSERT INTO cafe_accounts(email,display_name,salt,digest,rounds) VALUES(?,?,?,?,?)")) {
            s.setString(1, email);
            s.setString(2, name);
            s.setBytes(3, salt);
            s.setBytes(4, digest);
            s.setInt(5, ROUNDS);
            s.executeUpdate();
        }
        if (role.equals("owner")) update(db,"INSERT INTO shops(slug,title,area,owner_email) VALUES(?,?,?,?)",slug,title,area,email);
        if (role.equals("owner")) update(db,"INSERT INTO branding(shop) VALUES(?)",slug);
        if (role.equals("worker")) {
            if (update(db,"INSERT INTO workers(email,shop) SELECT ?,slug FROM shops WHERE invite=? FOR UPDATE",email,code)!=1 ||
                update(db,"UPDATE shops SET invite=NULL WHERE invite=?",code)!=1)
                throw new IllegalArgumentException("Ask your owner for a new invitation code.");
        }
        });
    }

    String authenticate(String email, String secret) throws SQLException, GeneralSecurityException {
        try (Connection db = connect(); var s = db.prepareStatement(
                "SELECT display_name,salt,digest,rounds FROM cafe_accounts WHERE email=?")) {
            s.setString(1, email);
            try (var rows = s.executeQuery()) {
                boolean found = rows.next();
                byte[] candidate = hash(secret, found ? rows.getBytes(2) : new byte[16],
                    found ? rows.getInt(4) : ROUNDS);
                return found && MessageDigest.isEqual(candidate, rows.getBytes(3)) ? rows.getString(1) : null;
            }
        }
    }


    private Cafe.Brand brand(Connection db,String slug) throws SQLException {
        try (var s=query(db,"SELECT theme,tagline,tables_count,promo,percent_off,verified FROM branding WHERE shop=?",slug);
             var r=s.executeQuery()) {
            if (!r.next()) throw new IllegalArgumentException("Unknown café.");
            return new Cafe.Brand(r.getString(1),r.getString(2),r.getInt(3),r.getString(4),r.getInt(5),r.getBoolean(6));
        }
    }

    Cafe.Brand brand(String shop) throws SQLException {
        try (var db=connect()) { return brand(db,shop); }
    }

    void settings(String shop,String theme,String tagline,int tables,String promo,int percent) throws SQLException {
        transaction(db -> {
            update(db,"UPDATE shops SET revision=revision+1 WHERE slug=?",shop);
            update(db,"UPDATE branding SET theme=?,tagline=?,tables_count=?,promo=?,percent_off=? WHERE shop=?",
                theme,tagline,tables,promo,percent,shop);
        });
    }

    void verify(String shop,boolean value) throws SQLException {
        try (var db=connect()) {
            update(db,"UPDATE branding SET verified=? WHERE shop=? AND shop<>'demo'",value,shop);
        }
    }

    Map<String,String> owners() throws SQLException {
        Map<String,String> out=new HashMap<>();
        try (var db=connect(); var s=query(db,"SELECT slug,owner_email FROM shops WHERE owner_email IS NOT NULL");
             var r=s.executeQuery()) { while(r.next()) out.put(r.getString(1),r.getString(2)); }
        return out;
    }

    Map<String,Cafe.Rating> ratings() throws SQLException {
        var out=new HashMap<String,Cafe.Rating>();
        try (var db=connect(); var s=query(db,"""
             SELECT m.shop,m.verified,COUNT(b.stars),AVG(b.stars)
             FROM branding m LEFT JOIN tickets t ON t.shop=m.shop LEFT JOIN bills b ON b.receipt=t.receipt
             GROUP BY m.shop,m.verified
             """); var r=s.executeQuery()) {
            while(r.next()) out.put(r.getString(1),new Cafe.Rating(r.getBoolean(2),r.getInt(3),r.getDouble(4)));
        }
        return out;
    }

    void review(String email,String receipt,int stars,String note) throws SQLException {
        try (var db=connect()) {
            if (update(db,"UPDATE bills SET stars=?,feedback=? WHERE receipt=? AND buyer=? AND paid_at IS NOT NULL AND stars IS NULL",
                stars,note,receipt,email)!=1) throw new IllegalArgumentException("Review requires a completed, unrated purchase.");
        }
    }

    List<Cafe.Review> reviews(String shop) throws SQLException {
        var out=new ArrayList<Cafe.Review>();
        try (var db=connect(); var s=query(db,"""
            SELECT b.stars,b.feedback FROM bills b JOIN tickets t ON b.receipt=t.receipt
            WHERE t.shop=? AND b.stars IS NOT NULL ORDER BY b.paid_at DESC LIMIT 12
            """,shop); var r=s.executeQuery()) {
            while(r.next()) out.add(new Cafe.Review(r.getInt(1),r.getString(2)));
        }
        return out;
    }

    Cafe.Sales sales(String shop) throws SQLException {
        var days=new LinkedHashMap<String,Long>();
        var best=new LinkedHashMap<String,Long>();
        long revenue=0, savings=0, count=0;
        try (var db=connect()) {
            try (var s=query(db,"""
                SELECT CAST(b.paid_at AS DATE),SUM(b.due),SUM(b.gross-b.due),COUNT(*)
                FROM bills b JOIN tickets t ON b.receipt=t.receipt WHERE t.shop=? AND b.paid_at IS NOT NULL
                GROUP BY CAST(b.paid_at AS DATE) ORDER BY 1 DESC
                """,shop); var r=s.executeQuery()) {
                while (r.next()) {
                    if (days.size()<7) days.put(r.getString(1),r.getLong(2));
                    revenue+=r.getLong(2); savings+=r.getLong(3); count+=r.getLong(4);
                }
            }
            try (var s=query(db,"""
                SELECT l.item,SUM(l.units) FROM cafe_lines l JOIN bills b ON l.receipt=b.receipt
                JOIN tickets t ON t.receipt=l.receipt WHERE t.shop=? AND b.paid_at IS NOT NULL
                GROUP BY l.item ORDER BY 2 DESC,1 LIMIT 5
                """,shop); var r=s.executeQuery()) {
                while(r.next()) best.put(r.getString(1),r.getLong(2));
            }
        }
        return new Cafe.Sales(revenue,savings,count,days,best);
    }

    private Cafe.Quote quote(Connection db,String shop,String email,long gross,String code,boolean redeem) throws SQLException {
        var brand=brand(db,shop);
        long points=0;
        try (var s=query(db,"""
            SELECT COALESCE(SUM(CASE WHEN b.paid_at IS NULL THEN 0 ELSE FLOOR(b.due/2000.0) END - b.spent),0)
            FROM bills b JOIN tickets t ON t.receipt=b.receipt WHERE b.buyer=? AND t.shop=?
            """,email,shop); var r=s.executeQuery()) {
            if (r.next()) points=r.getLong(1);
        }
        boolean valid=!code.isEmpty() && code.equals(brand.promo());
        long discount=valid ? gross*brand.percent()/100 : 0;
        long spent=redeem ? Math.min(points,(gross-discount)/100) : 0;
        return new Cafe.Quote(gross,discount,points,spent,gross-discount-spent*100,valid);
    }

    Cafe.Quote quote(String shop,String email,long gross,String code,boolean redeem) throws SQLException {
        try (var db=connect()) { return quote(db,shop,email,gross,code,redeem); }
    }

    void checkout(String email,String receipt,String shop,String seat,int revision,Map<String,Integer> cart,
                  String coupon, boolean redeem, Cafe.Quote expected) throws SQLException {
        transaction(db -> {
            try (var s=query(db,"SELECT revision FROM shops WHERE slug=? FOR UPDATE",shop); var r=s.executeQuery()) {
                if (!r.next() || revision!=r.getInt(1)) throw new IllegalArgumentException("Menu changed. Review your cart again.");
            }
            var menu=menu(db,shop);
            update(db,"INSERT INTO tickets(receipt,shop,seat,stage) VALUES(?,?,?,'New')",receipt,shop,seat);
            long gross=0;
            for (var entry:cart.entrySet()) {
                var item=menu.get(entry.getKey());
                if (item==null || !item.active()) throw new IllegalArgumentException("Remove unavailable items first.");
                gross+=(long)item.price()*entry.getValue();
                update(db,"INSERT INTO cafe_lines(receipt,email,item,units,cents) VALUES(?,?,?,?,?)",
                    receipt,email,item.name(),entry.getValue(),item.price());
            }
            var q=quote(db,shop,email,gross,coupon,redeem);
            if (!q.equals(expected) || !coupon.isEmpty() && !q.valid())
                throw new IllegalArgumentException("Check the coupon and review your updated total.");
            update(db,"INSERT INTO bills(receipt,buyer,gross,discount,spent,due) VALUES(?,?,?,?,?,?)",
                receipt,email,gross,q.discount(),q.spent(),q.due());
        });
    }

    void advance(String shop,String receipt,String stage) throws SQLException {
        var next=Map.of("New","Preparing","Preparing","Ready","Ready","Completed").get(stage);
        transaction(db -> {
            if (next==null || update(db,"UPDATE tickets SET stage=? WHERE shop=? AND receipt=? AND stage=?",next,shop,receipt,stage)!=1)
                throw new IllegalArgumentException("Order unavailable or already updated.");
            if ("Completed".equals(next)) update(db,"UPDATE bills SET paid_at=CURRENT_TIMESTAMP WHERE receipt=?",receipt);
        });
    }

    List<Cafe.Line> history(String email,String shop) throws SQLException {
        var result=new ArrayList<Cafe.Line>();
        String sql="""
            SELECT l.receipt,l.placed,l.item,l.units,l.cents,t.stage,t.seat,s.title,a.display_name,b.due,b.stars
            FROM cafe_lines l JOIN cafe_accounts a ON a.email=l.email
            LEFT JOIN tickets t ON t.receipt=l.receipt LEFT JOIN shops s ON s.slug=t.shop LEFT JOIN bills b ON b.receipt=t.receipt WHERE
            """ + (email==null?"t.shop=?":"l.email=?") +
            " ORDER BY CASE WHEN t.stage='Completed' THEN 1 ELSE 0 END,l.placed DESC,l.receipt,l.item";
        try (var db=connect(); var s=query(db,sql,email==null?shop:email); var r=s.executeQuery()) {
            while (r.next()) result.add(new Cafe.Line(r.getString(1),r.getTimestamp(2),r.getString(3),r.getInt(4),
                r.getInt(5),r.getString(6),r.getString(7),r.getString(8),r.getString(9),r.getObject(10,Long.class),r.getInt(11)));
        }
        return result;
    }
}
