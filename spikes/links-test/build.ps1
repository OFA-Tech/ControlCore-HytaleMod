# Compiles the two throwaway mods into build/. It does not start or install anything.
$ErrorActionPreference = 'Stop'
$root = Resolve-Path "$PSScriptRoot\..\.."
$server = Get-ChildItem "$env:USERPROFILE\.gradle\caches\modules-2\files-2.1\com.hypixel.hytale\Server\0.8.3" -Recurse -Filter Server-0.8.3.jar |
    Select-Object -First 1
if (-not $server) { throw 'Server-0.8.3.jar is not in the Gradle cache.' }
$core = Get-ChildItem "$root\build\libs" -Filter 'ControlCore-*.jar' | Where-Object Name -NotMatch 'sources|javadoc'
if (@($core).Count -ne 1) { throw 'Expected one ControlCore jar in build\libs. Run gradlew clean build -Pstrict first.' }
$out = "$PSScriptRoot\build"
if (Test-Path $out) { Remove-Item $out -Recurse }
New-Item "$out\classes" -ItemType Directory | Out-Null
$sources = Get-ChildItem "$PSScriptRoot\a\src", "$PSScriptRoot\b\src" -Recurse -Filter *.java | ForEach-Object FullName
javac --release 25 -encoding UTF-8 -proc:none -cp "$($server.FullName);$($core.FullName)" -d "$out\classes" $sources
if ($LASTEXITCODE) { throw 'javac failed' }
foreach ($mod in 'a', 'b') {
    $jar = "$out\LinkTest$($mod.ToUpper()).jar"
    jar --create --file $jar -C "$PSScriptRoot\$mod\resources" . -C "$out\classes" "dev/linktest/$mod"
    if ($LASTEXITCODE) { throw 'jar failed' }
    jar --list --file $jar
}
Copy-Item $core.FullName "$out\ControlCore.jar"