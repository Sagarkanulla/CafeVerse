$ErrorActionPreference = 'Stop'
Push-Location (Split-Path $PSScriptRoot)
try {
    & "$PSScriptRoot\dependencies.ps1"
    New-Item -ItemType Directory -Force WEB-INF/classes | Out-Null
    $compiler = Join-Path $env:JAVA_HOME 'bin/javac.exe'
    $jar = Join-Path $env:JAVA_HOME 'bin/jar.exe'
    $api = Join-Path $env:CATALINA_HOME 'lib/servlet-api.jar'
    & $compiler --release 17 -encoding UTF-8 -cp "$api;WEB-INF/lib/*" -d WEB-INF/classes WEB-INF/src/Cafe.java WEB-INF/src/Store.java
    if ($LASTEXITCODE) { throw "Java compilation failed" }
    New-Item -ItemType Directory -Force WEB-INF/release | Out-Null
    & $jar "-J-Djava.io.tmpdir=$PSScriptRoot" --create --file WEB-INF/release/cafe.war cafe.css cafe.js LICENSE WEB-INF/NOTICE.txt WEB-INF/APACHE-2.0.txt WEB-INF/classes WEB-INF/lib WEB-INF/menu.txt WEB-INF/view.jsp WEB-INF/web.xml
    if ($LASTEXITCODE) { throw "WAR packaging failed" }
} finally {
    Pop-Location
}
