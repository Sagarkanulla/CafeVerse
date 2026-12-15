param([switch]$Stop,[switch]$Wifi)
$ErrorActionPreference = 'Stop'
$homeDir = 'C:\apache\apache-tomcat-10.1.15'
$java = 'C:\Program Files\Java\jdk-21.0.8\bin\java.exe'
if ($env:CATALINA_HOME -and (Test-Path "$env:CATALINA_HOME\lib\jakartaee-migration-*.jar")) { $homeDir=$env:CATALINA_HOME }
if ($env:JAVA_HOME -and (Test-Path "$env:JAVA_HOME\bin\java.exe") -and !(Test-Path $java)) { $java=Join-Path $env:JAVA_HOME 'bin/java.exe' }
$base = Join-Path $env:LOCALAPPDATA 'CafeChat\Tomcat'
$url = 'http://localhost:8080/cafe/'
$pidFile = Join-Path $base 'server.pid'
$running = $null
if (Test-Path $pidFile) {
    $serverId = [int](Get-Content $pidFile)
    $running = Get-CimInstance Win32_Process -Filter "ProcessId=$serverId" |
        Where-Object { $_.Name -eq 'java.exe' -and $_.CommandLine.Contains("-Dcatalina.base=$base") }
}
if ($Stop) {
    if ($running) { Stop-Process -Id $serverId; Wait-Process -Id $serverId -ErrorAction SilentlyContinue }
    return
}
if (!$running) {
    if (Get-NetTCPConnection -LocalPort 8080 -State Listen -ErrorAction SilentlyContinue) {
        throw 'Port 8080 is in use by another server.'
    }
    foreach ($dir in 'logs','temp','work','webapps','conf/Catalina/localhost') {
        New-Item -ItemType Directory -Force -Path (Join-Path $base $dir) | Out-Null
    }
    Copy-Item "$homeDir\conf\web.xml","$homeDir\conf\catalina.properties","$homeDir\conf\logging.properties" -Destination "$base\conf" -Force
    $extra = ''
    $publicUrl = 'http://localhost:8080/cafe'
    if ($Wifi) {
        $ip = Get-NetIPAddress -AddressFamily IPv4 -InterfaceAlias 'Wi-Fi' -AddressState Preferred |
            Where-Object { $_.IPAddress -match '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } |
            Select-Object -First 1 -ExpandProperty IPAddress
        if (!$ip) { throw 'No private Wi-Fi address found.' }
        $extra = "<Connector address=`"$ip`" port=`"8080`" protocol=`"HTTP/1.1`"/>"
        $publicUrl = "http://${ip}:8080/cafe"
    }
    if ($env:CAFE_PUBLIC_URL) { $publicUrl=$env:CAFE_PUBLIC_URL }
    @"
<Server port="-1"><Service name="Catalina">
  <Connector address="127.0.0.1" port="8080" protocol="HTTP/1.1"/>
  $extra
  <Engine name="Catalina" defaultHost="localhost">
    <Host name="localhost" appBase="webapps" autoDeploy="false"/>
  </Engine>
</Service></Server>
"@ | Set-Content "$base\conf\server.xml" -Encoding ascii
    Copy-Item "$PSScriptRoot\release\cafe.war" "$base\cafe.war" -Force
    $war = [Security.SecurityElement]::Escape("$base\cafe.war")
    "<Context docBase=`"$war`" unpackWAR=`"false`"/>" | Set-Content "$base\conf\Catalina\localhost\cafe.xml" -Encoding UTF8
    $argsList = @(
        "-Dcafe.base=$publicUrl",
        "-Dcatalina.home=$homeDir", "-Dcatalina.base=$base", "-Djava.io.tmpdir=$base\temp",
        '-cp', "$homeDir\bin\bootstrap.jar;$homeDir\bin\tomcat-juli.jar",
        'org.apache.catalina.startup.Bootstrap','start'
    ) | ForEach-Object { '"' + $_ + '"' }
    if (!$env:CAFE_ADMIN_KEY) {
        $keyPath = Join-Path $base 'admin-key.txt'
        if (!(Test-Path $keyPath)) {
            ([guid]::NewGuid().ToString('N') + [guid]::NewGuid().ToString('N')) | Set-Content $keyPath -Encoding ascii
        }
        $env:CAFE_ADMIN_KEY = Get-Content $keyPath -Raw
        $env:CAFE_ADMIN_KEY = $env:CAFE_ADMIN_KEY.Trim()
    }
    $server = Start-Process -FilePath $java -ArgumentList $argsList -WorkingDirectory $base -WindowStyle Hidden -PassThru -RedirectStandardOutput "$base\logs\out.log" -RedirectStandardError "$base\logs\err.log"
    $server.Id | Set-Content $pidFile
}
for ($i=0; $i -lt 30; $i++) {
    if ($server -and $server.HasExited) { break }
    try {
        $page = Invoke-WebRequest -UseBasicParsing -Uri $url -TimeoutSec 10
        if ($page.Content.Contains('Explore caf')) { Write-Output "CafeVerse ready at $url $publicUrl"; return }
    } catch { Start-Sleep -Milliseconds 500 }
}
Get-Content "$base\logs\err.log" -Tail 35
throw 'CafeVerse failed to start.'
