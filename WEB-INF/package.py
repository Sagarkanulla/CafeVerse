"""Run after build.ps1 to make source and hosting archives without private data."""
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED
import shutil

web = Path(__file__).resolve().parent
root = web.parent
out = web / "release"
war = out / "cafe.war"
config = ["compose.yaml", ".env.example", "server.xml", "Caddyfile", "README.md"]
with ZipFile(war) as built:
    assert built.testzip() is None
    assert {"cafe.css", "cafe.js", "WEB-INF/view.jsp"} <= set(built.namelist())
shutil.copyfile(war, web / "cafe.war")
source = out / "CafeVerse-source.zip"
hosting = out / "CafeVerse-deploy.zip"
with ZipFile(source, "w", ZIP_DEFLATED) as z:
    for name in ("LICENSE","cafe.css","cafe.js"):
        z.write(root / name, name)
    for name in ("build.ps1","dependencies.ps1","allow-wifi.ps1","local.ps1","APACHE-2.0.txt",
                 "NOTICE.txt","menu.txt","src/Cafe.java","src/Store.java","package.py","smoke.py",
                 "view.jsp","web.xml"):
        z.write(web / name, "WEB-INF/"+name)
    z.write(web / "README.md", "README.md")
    for name in config:
        z.write(root / "deploy" / name,"deploy/"+name)
with ZipFile(hosting, "w", ZIP_DEFLATED) as z:
    z.write(war, "cafe.war")
    z.write(web / "README.md", "CafeVerse.md")
    for name in config:
        z.write(root / "deploy" / name,name)
for path in (source,hosting):
    with ZipFile(path) as z:
        assert z.testzip() is None
        print(path, len(z.namelist()), "files")
