# Compila PC Master Cleaner y deja la carpeta portable (con su .exe) en dist\
# Uso:  powershell -ExecutionPolicy Bypass -File build.ps1      (desde esta carpeta)
Set-Location $PSScriptRoot
$jdk = Join-Path $env:USERPROFILE ".gradle\jdks\jetbrains_s_r_o_-21-amd64-windows.2"
if (-not (Test-Path "$jdk\bin\jpackage.exe")) { $jdk = "C:\Program Files\Android\Android Studio\jbr" }
$env:JAVA_HOME = $jdk
$env:JAVA_TOOL_OPTIONS = "-Djdk.net.unixdomain.tmpdir=C:\pmcuds"   # truco de esta PC para el daemon de Gradle
.\gradlew.bat createDistributable --console=plain
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$ver = (Select-String -Path build.gradle.kts -Pattern 'val appVersion = "([^"]+)"').Matches[0].Groups[1].Value
$out = "dist\PC Master Cleaner $ver"
if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Force dist | Out-Null
Copy-Item "build\compose\binaries\main\app\PC Master Cleaner" $out -Recurse
$sha = (Get-FileHash "$out\PC Master Cleaner.exe" -Algorithm SHA256).Hash
Set-Content "dist\PC Master Cleaner $ver.sha256" "$sha  PC Master Cleaner.exe"
"Listo: $out\PC Master Cleaner.exe"
"SHA256: $sha"

# Instalador (Inno Setup): dist\installer\<version>\PC Master Cleaner Setup <version>.exe
$iscc = @("$env:ProgramFiles\Inno Setup 7\ISCC.exe", "${env:ProgramFiles(x86)}\Inno Setup 6\ISCC.exe") | Where-Object { Test-Path $_ } | Select-Object -First 1
if (-not $iscc) { "Inno Setup no está instalado: se omite el instalador."; exit 0 }
& $iscc /Q "/DMyAppVersion=$ver" "PC Master Cleaner.iss"
if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
$setup = "dist\installer\$ver\PC Master Cleaner Setup $ver.exe"
$h = (Get-FileHash $setup -Algorithm SHA256).Hash
Set-Content "$setup.sha256" "$h  PC Master Cleaner Setup $ver.exe"
"Instalador: $setup"
"SHA256: $h"
