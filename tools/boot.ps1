# Запускает сервер выбранного канала (release или pre-release) с модами из servertest\mods
# и печатает строки про TriOrb и версию. Сервер останавливается после загрузки ассетов.
param([string]$Channel = 'pre-release')
$t = 'E:\Projects\Games\HytaleTriOrb\servertest'
$pkg = "E:\Games\Hytale Game\install\$Channel\package"
Remove-Item "$t\out.txt", "$t\err.txt" -ErrorAction SilentlyContinue
$pr = Start-Process -FilePath "$pkg\jre\latest\bin\java.exe" -ArgumentList @('-jar', "`"$pkg\game\latest\Server\HytaleServer.jar`"", '--bare', '--assets', "`"$pkg\game\latest\Assets.zip`"", '--disable-sentry', '--auth-mode', 'offline') -WorkingDirectory $t -RedirectStandardOutput "$t\out.txt" -RedirectStandardError "$t\err.txt" -PassThru -NoNewWindow
$deadline = (Get-Date).AddSeconds(150)
while (-not $pr.HasExited -and (Get-Date) -lt $deadline) {
    Start-Sleep 3
    if ((Get-Content "$t\out.txt" -Raw -ErrorAction SilentlyContinue) -match 'Loading common assets phase completed|Shutdown completed') { Start-Sleep 3; break }
}
if (-not $pr.HasExited) { Stop-Process -Id $pr.Id -Force }
Get-Content "$t\out.txt", "$t\err.txt" | Select-String -Pattern 'Booting up|TriOrb|pointbreak|target|Failed to load|Exception' |
    Where-Object { $_.Line -notmatch 'Unused key|Path:|Id:|Directory Modified|Loading (common )?assets from' } | Select-Object -First 15 | ForEach-Object Line
