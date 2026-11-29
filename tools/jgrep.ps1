# Ищет строку в байтах классов HytaleServer.jar и печатает имена классов, где она встречается.
param([string]$Needle, [string]$PathRe = '.*')
Add-Type -A System.IO.Compression.FileSystem
$z = [IO.Compression.ZipFile]::OpenRead('E:\Games\Hytale Game\install\release\package\game\latest\Server\HytaleServer.jar')
foreach ($e in $z.Entries) {
    if (-not $e.FullName.EndsWith('.class') -or $e.FullName -notmatch $PathRe) { continue }
    $ms = New-Object IO.MemoryStream; $s = $e.Open(); $s.CopyTo($ms); $s.Close()
    $t = [Text.Encoding]::ASCII.GetString($ms.ToArray())
    if ($t.Contains($Needle)) { $e.FullName }
}
$z.Dispose()
