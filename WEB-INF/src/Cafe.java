package cafe;

import jakarta.servlet.*;
import jakarta.servlet.http.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.sql.*;
import java.util.*;
import java.awt.image.BufferedImage;
import javax.imageio.ImageIO;
import com.google.zxing.*;

public final class Cafe extends HttpServlet {
    public record Shop(String id,String name,String area,int revision) {}
    public record Item(String id,String name,String category,String details,int price,boolean active,boolean photo) {}
    public record Access(String shop,String role) {}
    public record Line(String receipt, Timestamp placed,String item,int units,int price,String stage,
                       String seat,String shop,String customer,Long due,int stars) {}
    public record Brand(String theme,String tagline,int tables,String promo,int percent,boolean verified) {}
    public record Review(int stars,String note) {}
    public record Rating(boolean verified,int count,double average) {}
    public record Sales(long revenue,long savings,long orders,Map<String,Long> days,Map<String,Long> best) {}
    public record Quote(long gross,long discount,long points,long spent,long due,boolean valid) {}
    private final Map<AsyncContext,String> listeners=new java.util.concurrent.ConcurrentHashMap<>();

    private void listen(HttpServletRequest req,HttpServletResponse res,String shop) throws IOException {
        res.setContentType("text/event-stream");
        res.setHeader("X-Accel-Buffering","no");
        AsyncContext ctx=req.startAsync();
        ctx.setTimeout(45000);
        ctx.addListener(new AsyncListener() {
            public void onComplete(AsyncEvent e) { listeners.remove(ctx); }
            public void onError(AsyncEvent e) { listeners.remove(ctx); }
            public void onTimeout(AsyncEvent e) { listeners.remove(ctx); ctx.complete(); }
            public void onStartAsync(AsyncEvent e) {}
        });
        res.getWriter().write("retry: 1500\n: ready\n\n");
        res.flushBuffer();
        listeners.put(ctx,shop);
    }

    private void signal(String shop,String event) {
        listeners.forEach((ctx,target)->{
            if (shop.equals(target) && listeners.remove(ctx,target)) {
                try {
                    var writer=ctx.getResponse().getWriter();
                    writer.write("data: "+event+"\n\n");
                    writer.flush();
                    ctx.complete();
                } catch(IOException|IllegalStateException ignored) { }
            }
        });
    }

    private static int number(String value,int min,int max) {
        if (!value.matches("[0-9]{1,3}")) throw new IllegalArgumentException("Check the number entered.");
        int n=Integer.parseInt(value);
        if (n<min || n>max) throw new IllegalArgumentException("Number outside allowed range.");
        return n;
    }

    private static boolean adminChannel(HttpServletRequest req) {
        return req.isSecure() || "127.0.0.1".equals(req.getRemoteAddr()) || "::1".equals(req.getRemoteAddr());
    }
    private Store store;

    public static String escape(String s) {
        return Objects.toString(s,"").replace("&","&amp;").replace("<","&lt;").replace(">","&gt;")
                .replace("\"","&quot;").replace("'","&#39;");
    }

    public static String money(long n) {
        return "₹"+(n/100)+(n%100==0?"":String.format(Locale.ROOT,".%02d",n%100));
    }

    public void init() throws ServletException {
        try (var reader=new BufferedReader(new InputStreamReader(
                getServletContext().getResourceAsStream("/WEB-INF/menu.txt"),StandardCharsets.UTF_8))) {
            store=new Store();
            store.demo(reader.lines().map(l->l.split("\\|",4)).toList());
        } catch (Exception e) { throw new ServletException("Cannot start CafeVerse",e); }
    }

    private static String token() { return UUID.randomUUID().toString(); }
    private static String field(HttpServletRequest req,String key) { return Objects.toString(req.getParameter(key),"").strip(); }
    private static String required(HttpServletRequest req,String key,int max) {
        String value=field(req,key);
        if (value.isEmpty() || value.length()>max) throw new IllegalArgumentException("Check the "+key+" field.");
        return value;
    }

    @SuppressWarnings("unchecked")
    private Map<String,Integer> cart(HttpSession session,String slug) {
        String key="cart:"+slug;
        if (session.getAttribute(key)==null) session.setAttribute(key,new LinkedHashMap<String,Integer>());
        return (Map<String,Integer>)session.getAttribute(key);
    }

    private static String link(HttpServletRequest req,String slug) {
        String root=System.getProperty("cafe.base",System.getenv("CAFE_PUBLIC_URL"));
        if (root==null || root.isBlank()) root="http://localhost:"+req.getLocalPort()+req.getContextPath();
        return root.replaceAll("/+$","")+"/menu.html?c="+slug;
    }

    private void qr(HttpServletResponse res,String url) throws IOException {
        try {
            var matrix=new MultiFormatWriter().encode(url,BarcodeFormat.QR_CODE,640,640);
            var image=new BufferedImage(640,640,BufferedImage.TYPE_BYTE_BINARY);
            for (int y=0;y<640;y++) for(int x=0;x<640;x++) image.setRGB(x,y,matrix.get(x,y)?0:0xffffff);
            res.setContentType("image/png");
            ImageIO.write(image,"png",res.getOutputStream());
        } catch (WriterException e) { res.sendError(500); }
    }

    private static byte[] upload(Part part) throws IOException {
        if (part==null || part.getSize()==0) return null;
        try (var input=ImageIO.createImageInputStream(part.getInputStream())) {
            var readers=ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw new IllegalArgumentException("Choose a JPEG or PNG photo.");
            var reader=readers.next();
            try {
                reader.setInput(input);
                int w=reader.getWidth(0),h=reader.getHeight(0);
                if (!Set.of("JPEG","PNG").contains(reader.getFormatName().toUpperCase(Locale.ROOT))
                    || (long)w*h>16000000) throw new IllegalArgumentException("Use a JPEG or PNG up to 16 megapixels.");
                double scale=Math.min(1,900.0/Math.max(w,h));
                var img=new BufferedImage(Math.max(1,(int)(w*scale)),Math.max(1,(int)(h*scale)),BufferedImage.TYPE_INT_RGB);
                var g=img.createGraphics();
                try { g.drawImage(reader.read(0),0,0,img.getWidth(),img.getHeight(),null); }
                finally { g.dispose(); }
                var out=new ByteArrayOutputStream();
                ImageIO.write(img,"jpeg",out);
                return out.toByteArray();
            } finally { reader.dispose(); }
        } catch (IOException e) { throw new IllegalArgumentException("Unable to read photo."); }
    }

    protected void doGet(HttpServletRequest req,HttpServletResponse res) throws IOException,ServletException {
        res.setHeader("Cache-Control","no-store");
        String page=req.getServletPath().substring(1).replace(".jsp","").replace(".html","");
        var session=req.getSession();
        synchronized (session) {
            try {
                if (session.getAttribute("csrf")==null) session.setAttribute("csrf",token());
                String email=(String)session.getAttribute("email");
                var access=store.access(email);
                boolean staff=!access.shop().isEmpty();
                boolean owner=access.role().equals("owner");
                if (page.equals("events")) {
                    if (!staff) { res.sendError(403); return; }
                    listen(req,res,access.shop());
                    return;
                }
                if (page.equals("admin")) {
                    if (!adminChannel(req)) { res.sendError(403); return; }
                    if (Boolean.TRUE.equals(session.getAttribute("admin"))) req.setAttribute("owners",store.owners());
                }
                String slug=field(req,"c");
                if (Set.of("coffee","cake","gallery").contains(page)) { page="menu"; slug="demo"; }
                if (Set.of("cafe2","about").contains(page)) page="home";
                if (Set.of("manage","queue","sales","tables").contains(page)) {
                    if (!staff || !page.equals("queue") && !owner) { res.sendError(403); return; }
                    slug=access.shop();
                }
                var shops=store.shops();
                var shop=shops.get(slug);
                if ((!slug.isEmpty() || Set.of("menu","cart","qr","photo").contains(page)) && shop==null) {
                    res.sendError(404); return;
                }
                if (shop!=null) {
                    var brand=store.brand(slug);
                    req.setAttribute("brand",brand);
                    String table=field(req,"table");
                    if (!table.isEmpty()) {
                        if (!table.matches("[1-9][0-9]{0,2}") || Integer.parseInt(table)>brand.tables()) { res.sendError(404); return; }
                        if (page.equals("menu")) session.setAttribute("seat:"+slug,"Table "+table);
                    }
                    if (page.equals("qr")) { qr(res,link(req,slug)+(table.isEmpty()?"":"&table="+table)); return; }
                    if (page.equals("sales")) req.setAttribute("sales",store.sales(slug));
                    if (page.equals("menu") || page.equals("sales")) req.setAttribute("reviews",store.reviews(slug));
                }
                if (Set.of("home","admin","menu","sales").contains(page)) req.setAttribute("ratings",store.ratings());
                if (page.equals("photo")) {
                    var bytes=store.photo(slug,field(req,"id"));
                    if (bytes==null) { res.sendError(404); return; }
                    res.setContentType("image/jpeg");
                    res.getOutputStream().write(bytes);
                    return;
                }
                if (!Set.of("home","menu","cart","profile","manage","queue","login","signup","tables","sales","admin").contains(page)) {
                    res.sendError(404); return;
                }
                if (page.equals("profile") && email==null) { res.sendRedirect("login.html"); return; }
                if (page.equals("queue") || page.equals("profile"))
                    req.setAttribute("lines",store.history(page.equals("queue")?null:email,slug));
                if (page.equals("manage")) {
                    req.setAttribute("team",store.team(slug));
                    req.setAttribute("url",link(req,slug));
                }
                if (shop!=null) {
                    var items=store.menu(slug);
                    req.setAttribute("menu",items);
                    req.setAttribute("basket",cart(session,slug));
                    if (page.equals("cart")) {
                        session.setAttribute("receipt:"+slug,token());
                        long gross=0;
                        for (var e:cart(session,slug).entrySet()) gross+=(long)e.getValue()*items.get(e.getKey()).price();
                        var q=store.quote(slug,email,gross,Objects.toString(session.getAttribute("coupon:"+slug),""),
                            Boolean.TRUE.equals(session.getAttribute("redeem:"+slug)));
                        session.setAttribute("quote:"+slug,q);
                        req.setAttribute("quote",q);
                    }
                }
                req.setAttribute("shops",shops);
                req.setAttribute("shop",shop);
                req.setAttribute("access",access);
                req.setAttribute("page",page);
                req.setAttribute("message",session.getAttribute("message"));
                session.removeAttribute("message");
                req.getRequestDispatcher("/WEB-INF/view.jsp").forward(req,res);
            } catch (SQLException e) { log("Read failed",e); res.sendError(503); }
        }
    }

    protected void doPost(HttpServletRequest req,HttpServletResponse res) throws IOException,ServletException {
        req.setCharacterEncoding("UTF-8");
        var session=req.getSession(false);
        if (session==null) { res.sendError(403); return; }
        synchronized(session) {
            String path=req.getServletPath();
            if (path.equals("/product.html")) {
                try { req.getParts(); } catch (IllegalStateException e) { res.sendError(413); return; }
            }
            if (!field(req,"csrf").equals(session.getAttribute("csrf"))) { res.sendError(403); return; }
            String slug=field(req,"c");
            if (!slug.matches("[a-z0-9-]{0,64}")) { res.sendError(400); return; }
            String back=switch(path) {
                case "/login.jsp" -> "login.html";
                case "/signup.jsp" -> "signup.html";
                case "/admin.html","/verify.html" -> "admin.html";
                case "/review.html" -> "profile.html";
                case "/settings.html","/product.html","/team.html" -> "manage.html";
                case "/advance.html" -> "queue.html";
                default -> "cart.html";
            };
            try {
                String next=submit(req,session,slug);
                if (next==null) res.sendError(403);
                else res.sendRedirect(next);
            } catch (IllegalArgumentException | SQLIntegrityConstraintViolationException e) {
                session.setAttribute("message",e instanceof SQLException?"That entry already exists. Check your details.":e.getMessage());
                String role=field(req,"role");
                if (!Set.of("owner","worker","customer").contains(role)) role="customer";
                res.sendRedirect(back+"?role="+role+"&c="+slug);
            } catch (SQLException | GeneralSecurityException e) { log("Write failed",e); res.sendError(503); }
        }
    }

    private String submit(HttpServletRequest req,HttpSession session,String slug)
          throws SQLException,GeneralSecurityException,IOException,ServletException {
        String path=req.getServletPath();
        String email=(String)session.getAttribute("email");
        if (path.equals("/logout.html")) { session.invalidate(); return "home.html"; }
        if (path.equals("/admin.html") && adminChannel(req)) {
            String key=System.getenv("CAFE_ADMIN_KEY");
            if (key==null || key.length()<32 || !java.security.MessageDigest.isEqual(
                key.getBytes(StandardCharsets.UTF_8),field(req,"key").getBytes(StandardCharsets.UTF_8)))
                throw new IllegalArgumentException("Administrator access denied.");
            req.changeSessionId();
            session.setAttribute("csrf",token());
            session.setAttribute("admin",true);
            return "admin.html";
        }
        if (path.equals("/verify.html") && adminChannel(req) && Boolean.TRUE.equals(session.getAttribute("admin"))) {
            store.verify(field(req,"shop"),field(req,"value").equals("yes"));
            return "admin.html";
        }
        if (path.equals("/login.jsp") || path.equals("/signup.jsp")) {
            if (email!=null) return "home.html";
            boolean signup=path.equals("/signup.jsp");
            String role=field(req,"role");
            if (!Set.of("owner","worker","customer").contains(role)) return null;
            email=required(req,"email",254).toLowerCase(Locale.ROOT);
            String secret=Objects.toString(req.getParameter("password"),"");
            if (!email.matches("[^\\s@]+@[^\\s@]+\\.[^\\s@]+") || secret.length()<12 || secret.length()>128)
                throw new IllegalArgumentException("Check your email and password length.");
            String name;
            if (signup) {
                name=required(req,"name",80);
                String title=role.equals("owner")?required(req,"cafe",80):"";
                String area=role.equals("owner")?required(req,"area",80):"";
                String code=role.equals("worker")?required(req,"code",36):"";
                String prefix=title.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9]+","-").replaceAll("^-|-$","");
                if (prefix.isEmpty()) prefix="cafe";
                store.register(email,name,secret,role,prefix.substring(0,Math.min(45,prefix.length()))+"-"+token().substring(0,8),title,area,code);
            } else name=store.authenticate(email,secret);
            if (name==null || !store.access(email).role().equals(role))
                throw new IllegalArgumentException("Check your account type, email and password.");
            req.changeSessionId();
            session.setAttribute("csrf",token());
            session.setAttribute("email",email);
            session.setAttribute("name",name);
            if (role.equals("owner")) return "manage.html";
            if (role.equals("worker")) return "queue.html";
            if (slug.isEmpty()) return "home.html";
            return (cart(session,slug).isEmpty()?"menu":"cart")+".html?c="+slug;
        }
        var access=store.access(email);
        String assigned=access.shop();
        if (path.equals("/advance.html") && !assigned.isEmpty()) {
            store.advance(assigned,field(req,"receipt"),field(req,"stage"));
            signal(assigned,"changed");
            return "queue.html";
        }
        if (path.equals("/settings.html") && access.role().equals("owner")) {
            String theme=field(req,"theme"), tagline=field(req,"tagline"), promo=field(req,"promo").toUpperCase(Locale.ROOT);
            if (!Set.of("chai","pearl","rose","midnight").contains(theme) || tagline.length()>120 ||
                !promo.matches("[A-Z0-9]{0,20}")) throw new IllegalArgumentException("Check theme, tagline and coupon code.");
            store.settings(assigned,theme,tagline,number(field(req,"tables"),1,100),promo,
                promo.isEmpty()?0:number(field(req,"percent"),1,90));
            session.setAttribute("message","Café settings saved.");
            return "manage.html";
        }
        if (path.equals("/review.html") && email!=null && access.role().equals("customer")) {
            String note=field(req,"note");
            if (note.length()>400) return null;
            store.review(email,field(req,"receipt"),number(field(req,"stars"),1,5),note);
            session.setAttribute("message","Thank you for your review.");
            return "profile.html";
        }
        if (path.equals("/team.html") && access.role().equals("owner")) {
            String remove=field(req,"remove");
            String code=token();
            store.teamAction(assigned,code,remove);
            session.setAttribute("message",remove.isEmpty()?"One-use worker code · "+code:"Worker access removed.");
            return "manage.html";
        }
        if (path.equals("/product.html") && access.role().equals("owner")) {
            String id=field(req,"id"),price=field(req,"price"),details=field(req,"details");
            if (!price.matches("[0-9]{1,5}(\\.[0-9]{1,2})?") || details.length()>300)
                throw new IllegalArgumentException("Check price and description.");
            int paise=new java.math.BigDecimal(price).movePointRight(2).intValueExact();
            if (paise<1) throw new IllegalArgumentException("Enter a positive price.");
            store.product(assigned,new Item(id.isEmpty()?token():id,required(req,"title",80),
                required(req,"category",40),details,paise,req.getParameter("active")!=null,false),
                upload(req.getPart("photo")),id.isEmpty());
            session.setAttribute("message","Menu saved.");
            return "manage.html";
        }
        if (!access.role().equals("customer") || !store.shops().containsKey(slug)) return null;
        var basket=cart(session,slug);
        if (path.equals("/offer.html") && email!=null) {
            String code=field(req,"coupon").toUpperCase(Locale.ROOT);
            if (!code.matches("[A-Z0-9]{0,20}")) throw new IllegalArgumentException("Check the coupon code.");
            session.setAttribute("coupon:"+slug,code);
            session.setAttribute("redeem:"+slug,req.getParameter("redeem")!=null);
            session.removeAttribute("receipt:"+slug);
            return "cart.html?c="+slug;
        }
        if (path.equals("/cart.html")) {
            String id=field(req,"item"),q=field(req,"quantity");
            var item=store.menu(slug).get(id);
            if (item==null || !q.matches("[0-9]{1,2}")) return null;
            boolean add=field(req,"mode").equals("add");
            int units=Integer.parseInt(q)+(add?basket.getOrDefault(id,0):0);
            if (units>99 || !item.active() && units!=0) throw new IllegalArgumentException("Item unavailable or over the limit of 99.");
            if (units==0) basket.remove(id); else basket.put(id,units);
            session.removeAttribute("receipt:"+slug);
            if (add) session.setAttribute("message",item.name()+" added to cart.");
            return (add?"menu":"cart")+".html?c="+slug;
        }
        if (path.equals("/order_success.jsp")) {
            if (email==null) return "login.html?c="+slug;
            String receipt=field(req,"receipt");
            if (basket.isEmpty() || !receipt.equals(session.getAttribute("receipt:"+slug)))
                throw new IllegalArgumentException("Cart changed. Review it before ordering.");
            String seat=field(req,"seat");
            if (seat.length()>32 || !field(req,"revision").matches("[0-9]{1,9}")) return null;
            store.checkout(email,receipt,slug,seat.isBlank()?"Pickup":seat,Integer.parseInt(field(req,"revision")),basket,
                Objects.toString(session.getAttribute("coupon:"+slug),""),Boolean.TRUE.equals(session.getAttribute("redeem:"+slug)),
                (Quote)session.getAttribute("quote:"+slug));
            signal(slug,"new");
            for (String key:List.of("coupon:","redeem:","quote:","seat:")) session.removeAttribute(key+slug);
            basket.clear();
            session.removeAttribute("receipt:"+slug);
            session.setAttribute("message","Order placed. Pay at the counter.");
            return "profile.html?c="+slug;
        }
        return null;
    }
}
