<%@ page contentType="text/html;charset=UTF-8" pageEncoding="UTF-8" import="java.util.*,cafe.Cafe,static cafe.Cafe.*" %>
<%
String route=(String)request.getAttribute("page");
Cafe.Access access=(Cafe.Access)request.getAttribute("access");
Cafe.Shop shop=(Cafe.Shop)request.getAttribute("shop");
Map<String,Cafe.Shop> shops=(Map<String,Cafe.Shop>)request.getAttribute("shops");
Map<String,Cafe.Item> menu=(Map<String,Cafe.Item>)request.getAttribute("menu");
Map<String,Integer> cart=(Map<String,Integer>)request.getAttribute("basket");
String c=shop==null?"":shop.id(), suffix="?c="+c;
String user=(String)session.getAttribute("name");
String message=(String)request.getAttribute("message");
boolean owner=access.role().equals("owner"),staff=!access.shop().isEmpty(),queue=route.equals("queue");
String csrf="<input type=hidden name=csrf value=\""+session.getAttribute("csrf")+"\"><input type=hidden name=c value=\""+c+"\">";
String role=request.getParameter("role");
if (!"owner".equals(role) && !"worker".equals(role)) role="customer";
Cafe.Brand brand=(Cafe.Brand)request.getAttribute("brand");
Map<String,Cafe.Rating> ratings=(Map<String,Cafe.Rating>)request.getAttribute("ratings");
List<Cafe.Review> reviews=(List<Cafe.Review>)request.getAttribute("reviews");
String[] roles={"customer","owner","worker"};
String[] labels={"Customer","Shop owner","Worker"};
%>
<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title><%=shop==null?"Hyderabad":escape(shop.name())%> · CafeVerse</title>
<link rel="stylesheet" href="cafe.css">
<script defer src="cafe.js"></script>
</head>
<body data-theme="<%=brand==null?"chai":brand.theme()%>" data-page="<%=route%>">
<nav>
<a class="brand" href="home.html">CafeVerse<span>.</span></a>
<% if (shop!=null) { %><a translate="no" href="menu.html<%=suffix%>"><%=escape(shop.name())%></a><% } %>
<% if (owner) { %><a href="manage.html">My café</a><% } %>
<% if (staff) { %><a class="button" href="queue.html">Order queue</a><% }
if (user==null) { %>
<a href="login.html<%=suffix%>">Log in</a>
<% if (shop==null) { %><a class="button" href="signup.html?role=owner">List your café</a><% } %>
<% } else { if (!staff) { %><a href="profile.html<%=suffix%>">My orders</a><% } %>
<form method="post" action="logout.html"><%=csrf%><button class="plain">Log out</button></form>
<% } if (!staff && shop!=null) { %>
<a class="button" href="cart.html<%=suffix%>">Cart (<%=cart.values().stream().mapToInt(Integer::intValue).sum()%>)</a>
<% } %>
<select id="language" aria-label="Language"><option value="en">English</option><option value="te">తెలుగు</option><option value="hi">हिन्दी</option></select>
</nav>
<% if(owner && Set.of("manage","sales","tables","queue").contains(route)) { %>
<div class="subnav tabs"><a href="manage.html">Menu &amp; team</a><a href="manage.html#brand">Appearance &amp; offers</a><a href="tables.html">Table QRs</a><a href="sales.html">Sales</a></div>
<% } %>
<main>
<% if (message!=null) { %><p role="status"><%=escape(message)%></p><% } %>
<% if(route.equals("admin")) {
Map<String,String> owners=(Map<String,String>)request.getAttribute("owners");
%>
<h1>Platform admin</h1>
<% if (owners==null) { %>
<form class="panel" method="post" action="admin.html"><%=csrf%>
<label>Administrator key<input type="password" name="key" required autocomplete="off"></label>
<button>Unlock</button></form>
<% } else { %>
<div class="row"><strong><%=owners.size()%> registered cafés</strong>
<form action="logout.html" method="post"><%=csrf%><button>End admin session</button></form></div>
<p>Check the owner’s identity and café address before awarding a verified badge. Unverified cafés stay listed.</p>
<% for(var entry:owners.entrySet()) {
var listed=shops.get(entry.getKey());
boolean verified=ratings.get(listed.id()).verified(); %>
<article><small><%=verified?"Verified":"Awaiting review"%></small>
<h2><a href="menu.html?c=<%=listed.id()%>"><%=escape(listed.name())%></a></h2>
<p><%=escape(listed.area())%> · <%=escape(entry.getValue())%></p>
<form method="post" action="verify.html"><%=csrf%><input type="hidden" name="shop" value="<%=listed.id()%>">
<button name="value" value="<%=verified?"no":"yes"%>"><%=verified?"Revoke verification":"Verify café"%></button></form></article>
<% } } } else if(route.equals("tables")) { %>
<small translate="no"><%=escape(shop.name())%></small>
<h1>Table signs</h1>
<p>Each QR opens this menu with the table filled in. Change the table count in <a href="manage.html#brand">café settings</a>.</p>
<button onclick="window.print()">Print all tables</button>
<section class="grid signs">
<% for(int i=1;i<=brand.tables();i++) { %>
<article class="poster"><small translate="no"><%=escape(shop.name())%></small><h2>Table <%=i%></h2>
<img class="qr" src="qr.html?c=<%=c%>&amp;table=<%=i%>" alt="Table <%=i%> QR">
<strong>Scan to order</strong><a download="<%=c%>-<%=i%>.png" href="qr.html?c=<%=c%>&amp;table=<%=i%>">Download QR</a></article>
<% } %></section>
<% } else if(route.equals("sales")) {
Cafe.Sales sales=(Cafe.Sales)request.getAttribute("sales");
long max=sales.days().values().stream().mapToLong(Long::longValue).max().orElse(0);
%>
<small translate="no"><%=escape(shop.name())%> · PAID AT COUNTER</small><h1>Sales</h1>
<div class="grid stats">
<article><small>NET SALES</small><h2><%=money(sales.revenue())%></h2><%=sales.orders()%> paid orders</article>
<article><small>AVERAGE ORDER</small><h2><%=money(sales.orders()==0?0:sales.revenue()/sales.orders())%></h2></article>
<article><small>DISCOUNTS &amp; POINTS</small><h2><%=money(sales.savings())%></h2></article>
</div>
<div class="workspace"><article><h2>Last seven sales days</h2>
<% if(sales.days().isEmpty()) { %><p>Complete a paid order to see your first sale.</p><% }
for(var day:sales.days().entrySet()) { %>
<div class="bar"><time><%=day.getKey()%></time><meter min="0" max="<%=Math.max(1,max)%>" value="<%=day.getValue()%>"></meter><b><%=money(day.getValue())%></b></div>
<% } %></article><article><h2>Top items</h2>
<% for(var best:sales.best().entrySet()) { %><p><%=escape(best.getKey())%> · <b><%=best.getValue()%> sold</b></p><% } %>
</article></div>
<% } else if (route.equals("home")) { %>
<section class="hero">
<div><small><span>HYDERABAD</span> &nbsp; / &nbsp; <span>CAFÉ DIRECTORY</span></small>
<h1>Every café.<br>A different <em>universe.</em></h1>
<p>Find a café near you or scan its table QR. Pick your favourites, order and follow along as they’re made.</p>
<a class="button" href="#cafes">Explore cafés ↓</a>
<% if (user==null) { %><a class="second" href="login.html?role=worker">Staff login →</a><% } %>
</div>
<div class="saucer" aria-hidden="true"><div class="cup"></div></div>
</section>
<section id="cafes">
<h2>Hyderabad cafés</h2>
<form class="row" action="home.html#cafes"><input name="q" aria-label="Search cafés" placeholder="Search by café or neighbourhood" value="<%=escape(request.getParameter("q"))%>"><button>Search</button></form>
<div class="grid">
<% int matches=0;
for (var s:shops.values()) {
String search=Objects.toString(request.getParameter("q"),"").strip().toLowerCase(Locale.ROOT);
if (!(s.name()+" "+s.area()).toLowerCase(Locale.ROOT).contains(search)) continue;
matches++;
%>
<a class="listing" href="menu.html?c=<%=s.id()%>"><small translate="no"><%=escape(s.area())%></small><h2 translate="no"><%=escape(s.name())%></h2>
<% var rating=ratings.get(s.id()); if(rating!=null && rating.verified()) { %><b class="badge">✓ Verified</b><% }
if(rating!=null && rating.count()>0) { %>★ <%=String.format(Locale.ROOT,"%.1f",rating.average())%> (<%=rating.count()%>)<% } %>
<p>View menu →</p></a>
<% } if (matches==0) { %><p>No cafés found. <a href="home.html#cafes">Show all</a></p><% } %>
</div></section>
<% } else if (route.equals("login") || route.equals("signup")) {
boolean signup=route.equals("signup");
%>
<section class="panel">
<small><%=shop==null?"CAFEVERSE":escape(shop.name())%></small>
<h1><%=signup?"Sign up":"Log in"%></h1>
<% if (user!=null) { %>Signed in as <%=escape(user)%>. Log out to switch accounts.
<% } else { %>
<div class="tabs">
<% for(int i=0;i<roles.length;i++) { %>
<a class="<%=roles[i].equals(role)?"selected":""%>" href="<%=route%>.html?role=<%=roles[i]%>&amp;c=<%=c%>"><%=labels[i]%></a>
<% } %></div>
<form method="post" action="<%=route%>.jsp"><%=csrf%>
<input type="hidden" name="role" value="<%=role%>">
<% if (signup) { %>
<label>Your name<input name="name" required maxlength="80" autocomplete="name"></label>
<% if (role.equals("owner")) { %>
<label>Café name<input name="cafe" required maxlength="80"></label>
<label>Neighbourhood or address in Hyderabad<input name="area" placeholder="e.g. Jubilee Hills, Road No. 36" required maxlength="80"></label>
<% } else if (role.equals("worker")) { %>
<label>One-use code from your café owner<input name="code" required maxlength="36"></label>
<% } } %>
<label>Email<input name="email" type="email" required maxlength="254" autocomplete="username"></label>
<label>Password (12–128 characters)<input name="password" type="password" required minlength="12" maxlength="128" autocomplete="<%=signup?"new":"current"%>-password"></label>
<button><%=signup?"Create account":"Log in"%></button></form>
<p><a href="<%=signup?"login":"signup"%>.html?role=<%=role%>&amp;c=<%=c%>"><%=signup?"Already registered? Log in":"Create an account"%></a></p>
<% } %></section>
<% } else if (route.equals("manage")) {
String url=(String)request.getAttribute("url");
Map<String,String> team=(Map<String,String>)request.getAttribute("team");
%>
<small>OWNER · <%=escape(shop.area())%></small>
<h1 translate="no"><%=escape(shop.name())%></h1>
<div class="workspace">
<section>
<% var editing=menu.get(Objects.toString(request.getParameter("edit"),"")); %>
<article id="editor">
<h2><%=editing==null?"Add a menu item":"Edit item"%></h2>
<form method="post" enctype="multipart/form-data" action="product.html"><%=csrf%>
<input type="hidden" name="id" value="<%=editing==null?"":editing.id()%>">
<label>Item name<input name="title" maxlength="80" required value="<%=editing==null?"":escape(editing.name())%>"></label>
<div class="pair">
<label>Category<input name="category" maxlength="40" required placeholder="Coffee, snacks…" value="<%=editing==null?"":escape(editing.category())%>"></label>
<label>Price in ₹<input type="number" name="price" required min="0.01" max="99999.99" step="0.01" value="<%=editing==null?"":java.math.BigDecimal.valueOf(editing.price(),2)%>"></label>
</div>
<label>Description<input name="details" maxlength="300" value="<%=editing==null?"":escape(editing.details())%>"></label>
<label>Photo · JPEG or PNG up to 3 MB<input type="file" name="photo" accept="image/jpeg,image/png"></label>
<label><input type="checkbox" name="active" <%=editing==null||editing.active()?"checked":""%>> Available to order</label>
<button>Save item</button> <% if (editing!=null) { %><a class="second" href="manage.html">Cancel</a><% } %>
</form>
</article>
<h2>Menu · <%=menu.size()%></h2>
<% for(var item:menu.values()) { %>
<div class="row"><strong translate="no"><%=escape(item.name())%></strong><%=item.active()?money(item.price()):"Hidden"%>
<a href="manage.html?edit=<%=item.id()%>#editor">Edit</a></div>
<% } %>
</section>
<aside>
<article id="brand">
<h2>Appearance &amp; offers</h2>
<form method="post" action="settings.html"><%=csrf%>
<div class="themes">
<% for(String t:List.of("chai","rose","pearl","midnight")) { %>
<label data-theme="<%=t%>"><input type="radio" name="theme" value="<%=t%>" <%=brand.theme().equals(t)?"checked":""%>><%=t%></label>
<% } %></div>
<label>Menu tagline<input name="tagline" maxlength="120" value="<%=escape(brand.tagline())%>"></label>
<label>Tables (1–100) <input type="number" name="tables" required min="1" max="100" value="<%=brand.tables()%>"></label>
<label>Coupon code<input name="promo" pattern="[a-zA-Z0-9]{0,20}" placeholder="Leave blank to disable" value="<%=escape(brand.promo())%>"></label>
<label>Discount (%) <input type="number" name="percent" min="1" max="90" value="<%=brand.percent()==0?10:brand.percent()%>"></label>
<button>Save settings</button>
</form></article>
<article class="poster">
<small>SCAN TO ORDER</small><h2 translate="no"><%=escape(shop.name())%></h2>
<img class="qr" src="qr.html<%=suffix%>" alt="Menu QR code">
<a href="<%=escape(url)%>"><%=escape(url)%></a>
<p><a download="<%=c%>.png" href="qr.html<%=suffix%>">Download QR</a> · <button class="plain" onclick="window.print()">Print sign</button></p>
</article>
<article><h2>Your team</h2>
<p>Share a code privately with one worker. They select Worker at signup. Creating a new code replaces the unused code.</p>
<form method="post" action="team.html"><%=csrf%><button>Create worker code</button></form>
<% for (var w:team.entrySet()) { %>
<form method="post" action="team.html"><%=csrf%>
<p><%=escape(w.getValue())%> · <%=escape(w.getKey())%></p>
<button name="remove" value="<%=escape(w.getKey())%>">Remove access</button></form>
<% } %></article>
</aside></div>
<% } else if (route.equals("menu")) { %>
<section class="mast">
<small><%=escape(shop.area())%> · <span>MENU</span></small>
<% if(brand.verified()) { %><b class="badge">✓ Verified</b><% } %>
<h1 translate="no"><%=escape(shop.name())%></h1>
<p translate="no"><%=escape(brand.tagline())%></p>
<% if(session.getAttribute("seat:"+c)!=null) { %><b><%=escape((String)session.getAttribute("seat:"+c))%></b> · <% } %>
<a href="#reviews"><%=ratings.get(c).count()%> reviews ↓</a></section>
<% if (staff) { %><p>Menu preview · Sign in as a customer to order.</p><% }
if (c.equals("demo")) { %><p>Demo café · Sample orders only. No food will be prepared.</p><% }
var categories=new LinkedHashSet<String>();
for(var item:menu.values()) if(item.active()) categories.add(item.category());
if(categories.isEmpty()) { %><p>This café has no available items yet.</p><% } %>
<div class="tabs">
<% int index=0; for(String cat:categories) { %><a href="#cat<%=index++%>"><%=escape(cat)%></a><% } %>
</div>
<% index=0; for(String cat:categories) { %>
<h2 id="cat<%=index++%>"><%=escape(cat)%></h2>
<div class="grid">
<% for (var item:menu.values()) { if (!item.active() || !cat.equals(item.category())) continue; %>
<article>
<% if (item.photo()) { %><img loading="lazy" src="photo.html?c=<%=c%>&amp;id=<%=item.id()%>" alt=""><% } %>
<h2 translate="no"><%=escape(item.name())%></h2><p translate="no"><%=escape(item.details())%></p>
<form class="row" method="post" action="cart.html"><%=csrf%>
<input type="hidden" name="mode" value="add">
<input type="hidden" name="item" value="<%=item.id()%>">
<strong><%=money(item.price())%></strong>
<% if (!staff) { %><input aria-label="Quantity for <%=escape(item.name())%>" type="number" name="quantity" value="1" required min="1" max="99">
<button>Add to cart</button><% } %></form>
</article>
<% } %></div>
<% } %>
<% } else if (route.equals("cart")) { long total=0; %>
<small translate="no"><%=escape(shop.name())%></small><h1>Your cart</h1>
<% if (cart.isEmpty()) { %><p>Your cart is empty.</p>
<% } else {
for (var entry:cart.entrySet()) {
    var item=menu.get(entry.getKey());
    long amount=(long)item.price()*entry.getValue();
    total+=amount;
%>
<form class="row" method="post" action="cart.html"><%=csrf%>
<input type="hidden" name="item" value="<%=item.id()%>">
<strong translate="no"><%=escape(item.name())%> <%=item.active()?"":"· Unavailable"%></strong>
<input aria-label="Quantity" type="number" name="quantity" min="0" max="99" required value="<%=entry.getValue()%>">
<button>Update</button><b><%=money(amount)%></b></form>
<% } %>
<p>Set quantity to 0 and update to remove an item.</p>
<% Cafe.Quote q=(Cafe.Quote)request.getAttribute("quote");
String code=Objects.toString(session.getAttribute("coupon:"+c),"");
if(user!=null) { %>
<article><h2>Rewards</h2><p><%=q.points()%> <span>points</span> · <span>Earn 1 point per ₹20 paid here. Each point saves ₹1.</span></p>
<form method="post" action="offer.html"><%=csrf%>
<label>Coupon code<input name="coupon" maxlength="20" value="<%=escape(code)%>"></label>
<label><input type="checkbox" name="redeem" <%=Boolean.TRUE.equals(session.getAttribute("redeem:"+c))?"checked":""%>> Use my points</label>
<button>Apply rewards</button></form>
<% if(!code.isEmpty() && !q.valid()) { %><p role="alert">Invalid coupon. Clear or change it and apply again.</p><% } %>
</article><% } if(q.due()!=total) { %>
<p>Subtotal <%=money(total)%> · Coupon −<%=money(q.discount())%> · Points −<%=money(q.spent()*100)%></p><% } %>
<h2>Total <%=money(q.due())%></h2>
<% if (user==null) { %><a class="button" href="login.html<%=suffix%>">Log in to order</a>
<% } else { %>
<form action="order_success.jsp" method="post"><%=csrf%>
<input type="hidden" name="receipt" value="<%=session.getAttribute("receipt:"+c)%>">
<input type="hidden" name="revision" value="<%=shop.revision()%>">
<label>Table number or pickup<input name="seat" maxlength="32" placeholder="Pickup" value="<%=escape((String)session.getAttribute("seat:"+c))%>"></label>
<button><%=c.equals("demo")?"Place demo order":"Place order · Pay at counter"%></button></form>
<% } } %>
<p><a href="menu.html<%=suffix%>">Back to menu</a></p>
<% } else {
List<Cafe.Line> lines=(List<Cafe.Line>)request.getAttribute("lines");
%>
<small><%=escape(user)%></small>
<% if(queue) { %><button id="sound" type="button">Enable sound</button><span id="live" role="status">Connecting…</span><% } %>
<h1><%=queue?"Order queue":"My orders"%></h1>
<div class="grid" id="orders">
<% if (lines.isEmpty()) { %><p>No orders yet.</p><% } %>
<% for (int i=0; i<lines.size();) {
var first=lines.get(i);
long total=0;
boolean legacy=first.stage()==null;
%>
<article data-order="<%=escape(first.receipt())%>" data-stage="<%=escape(first.stage())%>">
<small><%=legacy?"ARCHIVED":escape(first.stage())+" · "+escape(first.seat())%></small>
<h2><%=escape(queue?first.customer():legacy?"CafeVerse":first.shop())%></h2>
<time>#<%=escape(first.receipt().substring(0,8))%> · <%=first.placed().toLocalDateTime().withNano(0).toString().replace('T',' ')%></time>
<% while (i<lines.size() && first.receipt().equals(lines.get(i).receipt())) {
var line=lines.get(i++);
total+=(long)line.units()*line.price();
%>
<p><%=line.units()%> × <%=escape(line.item())%></p>
<% } %>
<strong>Total <%=legacy?String.format(Locale.US,"$%.2f",total/100.0):money(first.due()==null?total:first.due())%></strong>
<% if(first.due()!=null && first.due()<total) { %><p>Saved <%=money(total-first.due())%></p><% }
if(!queue && first.due()!=null && "Completed".equals(first.stage())) {
if(first.stars()>0) { %><p>★ <%=first.stars()%> / 5</p><% } else { %>
<details><summary>Rate your order</summary><form method="post" action="review.html"><%=csrf%>
<input type="hidden" name="receipt" value="<%=escape(first.receipt())%>">
<label>Rating <select name="stars"><% for(int j=5;j>0;j--) { %><option value="<%=j%>"><%=j%> ★</option><% } %></select></label>
<label>Public review<input name="note" maxlength="400"></label><button>Submit review</button>
</form></details><% } } %>
<% if (queue && !"Completed".equals(first.stage())) { %>
<form method="post" action="advance.html"><%=csrf%>
<input type="hidden" name="receipt" value="<%=first.receipt()%>">
<input type="hidden" name="stage" value="<%=first.stage()%>">
<button><%="New".equals(first.stage())?"Start preparing":"Preparing".equals(first.stage())?"Mark ready":"Confirm payment &amp; complete"%></button></form>
<% } %></article>
<% } %></div>
<% } %>
<% if(reviews!=null) { %>
<section id="reviews"><h2>Customer reviews</h2>
<% if(reviews.isEmpty()) { %><p>No reviews yet.</p><% } else { %>
<p>★ <%=String.format(Locale.ROOT,"%.1f",ratings.get(c).average())%> / 5 · <%=ratings.get(c).count()%> ratings</p>
<div class="grid"><% for(var rev:reviews) { %>
<article><strong><%="★".repeat(rev.stars())%></strong><p translate="no"><%=escape(rev.note())%></p></article>
<% } %></div><% } %></section><% } %>
</main>
</body></html>
