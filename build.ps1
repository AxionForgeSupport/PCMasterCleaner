# Compila PC Master Cleaner y deja la carpeta portable de cada version en dist\<version>\ (exe + sha256 juntos); el instalador en dist\installer\<version>\. Solo se conservan las 2 versiones mas nuevas.
# Uso:  powershell -ExecutionPolicy Bypass -File build.ps1      (desde esta carpeta)
Set-Location $PSScriptRoot
$jdk = Join-Path $env:USERPROFILE ".gradle\jdks\jetbrains_s_r_o_-21-amd64-windows.2"
if (-not (Test-Path "$jdk\bin\jpackage.exe")) { $jdk = "C:\Program Files\Android\Android Studio\jbr" }
$env:JAVA_HOME = $jdk
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=C:\pmcuds"   # truco de esta PC para el daemon de Gradle
.\gradlew.bat createDistributable --console=plain
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$ver = (Select-String -Path build.gradle.kts -Pattern 'val appVersion = "([^"]+)"').Matches[0].Groups[1].Value
$out = "dist\$ver"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force dist | Out-Null
Copy-Item "build\compose\binaries\main\app\PC Master Cleaner" $out -Recurse
$sha = (Get-FileHash "$out\PC Master Cleaner.exe" -Algorithm SHA256).Hash
Set-Content "$out\PC Master Cleaner.exe.sha256" "$sha  PC Master Cleaner.exe"
"Listo: $out\PC Master Cleaner.exe"
"SHA256: $sha"

# Instalador (Inno Setup): dist\installer\<version>\PC Master Cleaner Setup <version>.exe
$iscc = @("$env:ProgramFiles\Inno Setup 7\ISCC.exe", "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $iscc) { "Inno Setup no estÃ¡ instalado: se omite el instalador."; exit 0 }
& $iscc /Q "/DMyAppVersion=$ver" "PC Master Cleaner.iss"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$setup = "dist\installer\$ver\PC Master Cleaner Setup $ver.exe"
$h = (Get-FileHash $setup -Algorithm SHA256).Hash
Set-Content "$setup.sha256" "$h  PC Master Cleaner Setup $ver.exe"
"Instalador: $setup"
"SHA256: $h"

# Limpieza: dejar solo la version mas nueva y una anterior (en dist\ y en dist\installer\)
function Keep-Two($dir) {
    if (-not (Test-Path $dir)) { return }
    $dirs = Get-ChildItem $dir -Directory | Where-Object { $_.Name -match '^\d+(\.\d+)*$' } | Sort-Object { [version]$_.Name } -Descending
    $dirs | Select-Object -Skip 2 | ForEach-Object { Remove-Item $_.FullName -Recurse -Force; "Borrada version vieja: $($_.FullName)" }
}
Keep-Two "dist"
Keep-Two "dist\installer"
