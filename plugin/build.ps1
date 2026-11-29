# Сборка TriOrbPhysics.jar. Сервер Hytale собран под Java 25, а на этом ПК JDK 23,
# поэтому компилируем против копии HytaleServer.jar с пониженной версией классов (tools\Downgrade.java).
# -Channel release (по умолчанию, на нём играют) или pre-release: против какого сервера собирать.
param([string]$Channel = 'release')
$ErrorActionPreference = 'Stop'
$p = $PSScriptRoot
$jdk = 'C:\Users\POINTBREAK22\.jdks\openjdk-23.0.2\bin'
$api = if ($Channel -eq 'release') { "$p\..\tools\HytaleServer-api67.jar" } else { "$p\..\tools\HytaleServer-pre-api67.jar" }
if (Test-Path "$p\classes") { Remove-Item "$p\classes" -Recurse -Force }
$ErrorActionPreference = 'Continue'
& "$jdk\javac.exe" --release 23 -encoding UTF-8 -cp $api -d "$p\classes" (Get-ChildItem "$p\src" -Recurse -Filter *.java | ForEach-Object FullName)
if ($LASTEXITCODE -ne 0) { throw 'javac failed' }
$ErrorActionPreference = 'Stop'
Copy-Item "$p\manifest.json" "$p\classes\manifest.json"
if (Test-Path "$p\TriOrbPhysics.jar") { Remove-Item "$p\TriOrbPhysics.jar" }
& "$jdk\jar.exe" --create --file "$p\TriOrbPhysics.jar" -C "$p\classes" .
if ($LASTEXITCODE -ne 0) { throw 'jar failed' }
"built $p\TriOrbPhysics.jar against $Channel"
