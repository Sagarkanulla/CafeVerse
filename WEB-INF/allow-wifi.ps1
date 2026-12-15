# Run as Administrator only for a trusted Wi-Fi demo.
param([switch]$Remove)
$ErrorActionPreference='Stop'
$name='CafeChatLocalDemo8080'
if ($Remove) {
    Remove-NetFirewallRule -Name $name
    return
}
$base=Join-Path $env:LOCALAPPDATA 'CafeChat\Tomcat'
$serverId=[int](Get-Content "$base\server.pid")
$process=Get-CimInstance Win32_Process -Filter "ProcessId=$serverId"
if ($process.Name -ne 'java.exe' -or !$process.CommandLine.Contains("-Dcatalina.base=$base")) {
    throw 'Start the CafeVerse Wi-Fi server before enabling the firewall rule.'
}
$ip=Get-NetTCPConnection -LocalPort 8080 -State Listen -OwningProcess $serverId |
    Where-Object { $_.LocalAddress -match '^(192\.168\.|10\.|172\.(1[6-9]|2[0-9]|3[01])\.)' } |
    Select-Object -First 1 -ExpandProperty LocalAddress
if (!$ip) { throw 'No local Wi-Fi listener.' }
$profile=(Get-NetConnectionProfile -InterfaceAlias 'Wi-Fi').NetworkCategory.ToString()
if ($profile -notin 'Public','Private') { throw 'Unexpected network profile.' }
New-NetFirewallRule -Name $name -DisplayName 'CafeVerse demo - local Wi-Fi only' -Direction Inbound -Action Allow -Protocol TCP -LocalPort 8080 -LocalAddress $ip -RemoteAddress LocalSubnet -InterfaceAlias 'Wi-Fi' -Program $process.ExecutablePath -Profile $profile
