# Дизассемблирует классы HytaleServer.jar через javap 23: копирует .class, понижает номер версии до 67.
param([Parameter(ValueFromRemainingArguments = $true)][string[]]$Classes)
Add-Type -A System.IO.Compression.FileSystem
$jar = 'E:\Games\Hytale Game\install\release\package\game\latest\Server\HytaleServer.jar'
$tmp = 'E:\Projects\Games\HytaleTriOrb\tools\patched'
$z = [IO.Compression.ZipFile]::OpenRead($jar)
foreach ($c in $Classes) {
    $p = $c.Replace('.', '/') + '.class'
    $e = $z.GetEntry($p)
    if (-not $e) { "!! нет $p"; continue }
    $ms = New-Object IO.MemoryStream; $s = $e.Open(); $s.CopyTo($ms); $s.Close()
    $b = $ms.ToArray(); $b[6] = 0; $b[7] = 67
    $out = Join-Path $tmp $p
    New-Item -ItemType Directory -Force (Split-Path $out) | Out-Null
    [IO.File]::WriteAllBytes($out, $b)
    & 'C:\Users\POINTBREAK22\.jdks\openjdk-23.0.2\bin\javap.exe' -c -p -cp $tmp $c.Replace('/', '.')
}
$z.Dispose()
