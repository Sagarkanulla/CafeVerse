"""Run with Python 3, JAVA_HOME and CATALINA_HOME set. Uses a disposable Tomcat base."""
import http.cookiejar, os, re, shutil, socket, subprocess, tempfile, time
from pathlib import Path
from urllib import request, parse, error

home = Path(os.environ["CATALINA_HOME"])
java = Path(os.environ["JAVA_HOME"]) / "bin/java"
root = Path(__file__).resolve().parents[1]
with socket.socket() as sock:
    sock.bind(("127.0.0.1", 0))
    port = sock.getsockname()[1]
url = f"http://127.0.0.1:{port}/cafe/"
cookies = http.cookiejar.CookieJar()
client = request.build_opener(request.ProxyHandler({}), request.HTTPCookieProcessor(cookies))

def get(path, data=None, status=200):
    payload = parse.urlencode(data).encode() if data is not None else None
    try:
        response = client.open(url+path, payload, timeout=40)
    except error.HTTPError as exc:
        response = exc
    with response:
        body = response.read().decode("utf8", "replace")
        assert response.status == status, (path, response.status, body[:1600])
        return body

def csrf(body):
    return re.search('name=csrf value="([^"]+)"', body)[1]


def test():
    global client
    def browser():
        return request.build_opener(request.ProxyHandler({}),request.HTTPCookieProcessor(http.cookiejar.CookieJar()))
    def signup(role,email,**args):
        token=csrf(get("signup.html?role="+role))
        return get("signup.jsp",dict(csrf=token,role=role,name="<b>Test</b>",email=email+"@example.org",
                   password="sample-test-password",**args))
    def product(page, title, image=None, **kwargs):
        boundary="cafemultipartboundary"
        fields=dict(csrf=csrf(page),title=title,category="Coffee",details="Fresh",price="120.50",active="on",**kwargs)
        body=b""
        for k,v in fields.items():
            body+=f'--{boundary}\r\nContent-Disposition: form-data; name="{k}"\r\n\r\n{v}\r\n'.encode()
        if image:
            body+=f'--{boundary}\r\nContent-Disposition: form-data; name="photo"; filename="image.png"\r\nContent-Type: image/png\r\n\r\n'.encode()+image+b'\r\n'
        body+=f'--{boundary}--\r\n'.encode()
        response=client.open(request.Request(url+"product.html",data=body,headers={"Content-Type":"multipart/form-data; boundary="+boundary}))
        assert "Menu saved" in response.read().decode()

    assert "Explore cafés" in get("")
    assert get("menu.html?c=demo").count("Add to cart")==24
    get("manage.html",status=403)
    get("menu.html?c=missing",status=404)
    get("cart.html",dict(c="demo"),403)
    owner=client
    page=signup("owner","owner",cafe="Chai House",area="Hitech City")
    slug=re.search('qr.html\\?c=(chai-house-[a-z0-9]+)',page)[1]
    png=client.open(url+"qr.html?c="+slug).read()
    assert png.startswith(b"\x89PNG")
    try:
        import cv2, numpy as np
        img=cv2.imdecode(np.frombuffer(png,np.uint8),0)
        for size in (640,320,240,480):
            result=cv2.QRCodeDetector().detectAndDecode(cv2.resize(img,(size,size)))[0]
            if result: break
        assert result==url.replace("127.0.0.1","localhost")+"menu.html?c="+slug, result
        print("QR decoded",result)
    except ImportError:
        print("Install opencv-python to check QR decoding")
    product(page,"Irani Chai",png)
    page=get("team.html",dict(csrf=csrf(page)))
    code=re.search("worker code · ([a-f0-9-]+)",page)[1]
    settings=dict(csrf=csrf(page),theme="midnight",tagline="Hyderabad’s best",tables=8,promo="CITY10",percent=10)
    assert "settings saved" in get("settings.html",settings)
    assert "Table 8" in get("tables.html") and "Table 9" not in get("tables.html")
    get("qr.html?c="+slug+"&table=9",status=404)
    assert "paid orders" in get("sales.html")
    client=browser()
    get("verify.html",dict(csrf=csrf(get("login.html")),shop=slug,value="yes"),403)
    admin=get("admin.html",dict(csrf=csrf(get("admin.html")),key="a"*40))
    assert "registered cafés" in admin
    assert "Revoke verification" in get("verify.html",dict(csrf=csrf(admin),shop=slug,value="yes"))
    client=second=browser()
    other=signup("owner","second",cafe="Chai House",area="Banjara Hills")
    slug2=re.search('qr.html\\?c=(chai-house-[a-z0-9]+)',other)[1]
    assert slug2!=slug
    product(other,"Other special")
    client=worker=browser()
    assert "Order queue" in signup("worker","staff",code=code)
    get("manage.html",status=403)
    get("team.html",dict(csrf=csrf(get("queue.html"))),403)
    client=browser()
    assert "new invitation" in signup("worker","intruder",code=code)
    menu=get("menu.html?c="+slug+"&table=8")
    assert 'data-theme="midnight"' in menu and "Verified" in menu
    assert "Irani Chai" in menu and "Other special" not in menu
    item=re.search('name="item" value="([^"]+)"',menu)[1]
    assert client.open(url+"photo.html?c="+slug+"&id="+item).read().startswith(b"\xff\xd8")
    get("photo.html?c="+slug2+"&id="+item,status=404)
    get("cart.html",dict(csrf=csrf(menu),c=slug2,item=item,quantity=1),403)
    get("cart.html",dict(csrf=csrf(menu),c=slug,item=item,quantity=2,mode="add"))
    assert "empty" in get("cart.html?c="+slug2)
    cart=signup("customer","buyer",c=slug)
    assert "Total ₹241" in cart and 'value="Table 8"' in cart
    get("queue.html",status=403)
    def order(cart):
        return dict(csrf=csrf(cart),c=slug,receipt=re.search('name="receipt" value="([^"]+)"',cart)[1],
            revision=re.search('name="revision" value="([^"]+)"',cart)[1],seat="Table 8")
    buyer=client
    client=owner
    product(page,"New item")
    client=buyer
    cart=get("order_success.jsp",order(cart))
    assert "Menu changed" in cart
    cart=get("offer.html",dict(csrf=csrf(cart),c=slug,coupon="city10"))
    assert "Total ₹216.90" in cart
    data=order(cart)
    client=worker
    events=client.open(url+"events.html",timeout=10)
    client=buyer
    assert "Order placed" in get("order_success.jsp",data)
    assert "data: new" in events.read().decode()
    get("review.html",dict(csrf=csrf(cart),receipt=data["receipt"],stars=5,note="Early"))
    assert "Early" not in get("menu.html?c="+slug)
    assert "Cart changed" in get("order_success.jsp",data)
    client=second
    queue=get("queue.html?c="+slug)
    assert "Table 8" not in queue
    assert "unavailable" in get("advance.html",dict(csrf=csrf(queue),receipt=data["receipt"],stage="New",c=slug))
    client=worker
    queue=get("queue.html")
    assert "Table 8" in queue and "&lt;b&gt;Test" in queue
    for stage in ["New","Preparing","Ready"]:
        queue=get("advance.html",dict(csrf=csrf(queue),receipt=data["receipt"],stage=stage))
    assert "Completed" in queue
    client=buyer
    profile=get("profile.html")
    assert "Completed" in profile and profile.count("Total ₹216.90")==1
    review=dict(csrf=csrf(profile),receipt=data["receipt"],stars=5,note="<b>Good</b>")
    get("review.html",review)
    get("review.html",review)
    assert get("menu.html?c="+slug).count("&lt;b&gt;Good&lt;/b&gt;")==1
    get("cart.html",dict(csrf=csrf(profile),c=slug,item=item,quantity=1,mode="add"))
    rewarded=get("offer.html",dict(csrf=csrf(profile),c=slug,coupon="",redeem="on"))
    assert "Total ₹110.50" in rewarded
    assert "Order placed" in get("order_success.jsp",order(rewarded))
    get("cart.html",dict(csrf=csrf(profile),c=slug,item=item,quantity=1,mode="add"))
    repeat=get("offer.html",dict(csrf=csrf(profile),c=slug,coupon="",redeem="on"))
    assert "Total ₹120.50" in repeat and ">0 points" in repeat.replace("<span>","")
    assert "₹216.90" not in (second.open(url+"sales.html").read().decode())
    assert "₹216.90" in (owner.open(url+"sales.html").read().decode())
    get("logout.html",dict(csrf=csrf(profile)))
    token=csrf(get("login.html"))
    assert "Check your account" in get("login.jsp",dict(csrf=token,email="buyer@example.org",role="owner",password="sample-test-password"))
    get("login.jsp",dict(csrf=token,email="buyer@example.org",role="customer",password="sample-test-password"))
    assert "Completed" in get("profile.html")
    client=owner
    get("team.html",dict(csrf=csrf(page),remove="staff@example.org"))
    client=worker
    get("queue.html",status=403)
    print("Cafe smoke tests passed")

with tempfile.TemporaryDirectory() as directory:
    base = Path(directory)
    shutil.copytree(home/"conf",base/"conf")
    for sub in ["logs","temp","webapps","work","conf/Catalina/localhost"]:
        (base/sub).mkdir(parents=True,exist_ok=True)
    (base/"conf/server.xml").write_text(f"""
    <Server port="-1"><Service name="Catalina">
      <Connector address="127.0.0.1" port="{port}" protocol="HTTP/1.1"/>
      <Engine name="Catalina" defaultHost="localhost">
        <Host name="localhost" appBase="webapps" autoDeploy="false"/>
      </Engine></Service></Server>""")
    (base/"conf/Catalina/localhost/cafe.xml").write_text(f'<Context docBase="{(root/"WEB-INF/release/cafe.war").as_posix()}"/>')
    env = {k:v for k,v in os.environ.items() if not k.startswith("CAFE_")}
    env["CAFE_ADMIN_KEY"]="a"*40
    jars = os.pathsep.join(str(home/"bin"/jar) for jar in ("bootstrap.jar","tomcat-juli.jar"))
    with (base/"run.log").open("w") as log:
        proc = subprocess.Popen([str(java),f"-Dcatalina.home={home}",f"-Dcatalina.base={base}",
            f"-Djava.io.tmpdir={base/'temp'}","-cp",jars,"org.apache.catalina.startup.Bootstrap","start"],
            env=env,stdout=log,stderr=log)
        try:
            for _ in range(120):
                if proc.poll() is not None: raise RuntimeError("Tomcat stopped")
                try:
                    with socket.create_connection(("127.0.0.1",port),timeout=.3): break
                except OSError: time.sleep(.25)
            test()
        except Exception:
            print((base/"run.log").read_text(errors="replace")[-4000:])
            raise
        finally:
            proc.terminate()
            proc.wait()
