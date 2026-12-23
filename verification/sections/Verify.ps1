param(
    [Parameter(Mandatory=$true)][string]$ModJar,
    [Parameter(Mandatory=$true)][string]$FabricApiJar,
    [Parameter(Mandatory=$true)][string]$ClientClasspath,
    [int]$Rounds = 4
)
$ErrorActionPreference = 'Stop'
if ($Rounds -lt 1) { throw 'At least one round is required' }
$bin = Join-Path $env:JAVA_HOME bin
$temp = New-Item -ItemType Directory -Path (Join-Path ([IO.Path]::GetTempPath()) ('pingmod-fixture-'+[guid]::NewGuid()))
New-Item -ItemType Directory "$temp/mods","$temp/classes" | Out-Null
Copy-Item -LiteralPath $ModJar -Destination "$temp/mods/ping.jar"
Copy-Item -LiteralPath $FabricApiJar -Destination "$temp/mods/api.jar"
Copy-Item "$PSScriptRoot/*.java","$PSScriptRoot/*.json" $temp
Push-Location $temp
try {
    $renderer = & "$bin/jar.exe" tf mods/api.jar | Where-Object { $_ -match '^META-INF/jars/fabric-renderer-api-v1-[\w.+-]+\.jar$' }
    if (@($renderer).Count -ne 1) { throw 'Expected one nested Fabric renderer API' }
    & "$bin/jar.exe" xf mods/api.jar $renderer
    if ($LASTEXITCODE) { throw 'Fabric renderer API extraction failed' }
    $sources = (Get-ChildItem -File -Filter *.java).Name
    & "$bin/javac.exe" -proc:none -classpath "mods/ping.jar;$renderer;$ClientClasspath" -d classes @sources
    if ($LASTEXITCODE) { throw 'Test compilation failed' }
    & "$bin/jar.exe" cf mods/fixture.jar -C classes verify fabric.mod.json fixture.mixins.json
    if ($LASTEXITCODE) { throw 'Fixture packaging failed' }
    & "$bin/java.exe" "-Djava.awt.headless=true" "-Dpingmod.rounds=$Rounds" "-XX:ActiveProcessorCount=2" -Xmx512m -cp "classes;$ClientClasspath" TransformTest
    if ($LASTEXITCODE) { throw 'Verification failed' }
} finally {
    Pop-Location
}
