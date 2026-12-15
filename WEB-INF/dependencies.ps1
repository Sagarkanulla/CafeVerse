$ErrorActionPreference='Stop'
$dest=Join-Path $PSScriptRoot 'lib'
New-Item -ItemType Directory -Force $dest | Out-Null
function Get-CafeDependency($file,$path,$hash) {
    $target=Join-Path $dest $file
    if (!(Test-Path $target)) {
        Invoke-WebRequest "https://repo.maven.apache.org/maven2/$path" -OutFile $target
    }
    if ((Get-FileHash $target -Algorithm SHA256).Hash -ne $hash) { throw "Checksum mismatch for $file" }
}
Get-CafeDependency 'h2.jar' 'com/h2database/h2/2.3.232/h2-2.3.232.jar' '8DAE62D22DB8982C3DCB3826EDB9C727C5D302063A67EEF7D63D82DE401F07D3'
Get-CafeDependency 'zxing-core.jar' 'com/google/zxing/core/3.5.3/core-3.5.3.jar' '8D8064C1636FDAEF7189DD9055C7D59950A8940A12F2293956446EC3C109FD82'
