# Starts a Hytale server three times. ASK THE LEAD FIRST: only one Hytale server can run on this PC.
# Each start uses its own folder under run/ and stops by itself 20 seconds after startup.
$ErrorActionPreference = 'Stop'
if (Get-NetUDPEndpoint -LocalPort 5520 -ErrorAction SilentlyContinue) { throw 'UDP 5520 is in use: another Hytale server is running.' }
$build = "$PSScriptRoot\build"
$server = Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\com.hypixel.hytale\Server\0.8.3" -Recurse -Filter Server-0.8.3.jar |
    Select-Object -First 1
$assets = "$env:USERPROFILE\.gradle\caches\hytale-assets\release-0.8.3-Assets.zip"
foreach ($needed in $server.FullName, $assets, "$build\ControlCore.jar", "$build\LinkTestA.jar", "$build\LinkTestB.jar") {
    if (-not $needed -or -not (Test-Path $needed)) { throw "Missing: $needed" }
}
$starts = @(
    @{ Name = '1-a-first'; Mods = 'A', 'B'; Order = 'A', 'B' }
    @{ Name = '2-b-first'; Mods = 'A', 'B'; Order = 'B', 'A' }
    @{ Name = '3-only-a'; Mods = , 'A'; Order = , 'A' }
)
foreach ($start in $starts) {
    $run = "$PSScriptRoot\run\$($start.Name)"
    if (Test-Path $run) { Remove-Item $run -Recurse }
    New-Item "$run\mods" -ItemType Directory | Out-Null
    Copy-Item "$build\ControlCore.jar" "$run\mods"
    foreach ($mod in $start.Mods) { Copy-Item "$build\LinkTest$mod.jar" "$run\mods" }
    @{ Version = 4; ModLoadOrder = @($start.Order | ForEach-Object { "OFATechTest:LinkTest$_" }) } |
        ConvertTo-Json | Set-Content "$run\config.json"
    $java = Start-Process java -PassThru -NoNewWindow -WorkingDirectory $run -RedirectStandardOutput "$run\out.txt" -RedirectStandardError "$run\err.txt" -ArgumentList @(
        '-jar', "`"$($server.FullName)`"", '--assets', "`"$assets`"", '--disable-sentry', '--boot-command', 'cc-saves,cc-clashes')
    $null = $java.Handle # without this PowerShell loses the exit code
    if (-not $java.WaitForExit(180000)) {
        $java.Kill()
        Write-Warning "$($start.Name) did not stop by itself within 3 minutes and was killed (only this one, by its own process)."
    }
    "$($start.Name): exit code $($java.ExitCode)"
    $logs = @("$run\out.txt", "$run\err.txt") + @(Get-ChildItem "$run\logs" -Filter *.log -ErrorAction SilentlyContinue | ForEach-Object FullName)
    foreach ($log in $logs) {
        "--- $log"
        Select-String $log -Pattern 'LINKTEST|Clash in|damaged|linktest|SEVERE' | ForEach-Object Line
    }
}