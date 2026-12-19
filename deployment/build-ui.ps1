param([string]$WildFlyHome = $env:JBOSS_HOME)
$ErrorActionPreference = 'Stop'
if (!$WildFlyHome) { throw 'Set JBOSS_HOME or provide -WildFlyHome.' }
$api = Join-Path $WildFlyHome 'modules/system/layers/base/jakarta/servlet/api/main'
if (!(Test-Path "$api/jakarta.servlet-api*.jar")) { throw "Servlet API missing in $api" }
$root = Split-Path $PSScriptRoot
Push-Location $root
try {
    npm.cmd --prefix frontend run build
    if ($LASTEXITCODE) { throw 'Frontend build failed' }
    $stage = Join-Path 'target' ('ui-' + [guid]::NewGuid().ToString('N'))
    New-Item "$stage/WEB-INF/classes" -ItemType Directory -Force | Out-Null
    Copy-Item deployment/WEB-INF/*.xml "$stage/WEB-INF"
    javac --release 21 -encoding UTF-8 -cp "$api/*" -d "$stage/WEB-INF/classes" deployment/Entry.java
    if ($LASTEXITCODE) { throw 'Servlet build failed' }
    jar cf target/evalia-ui.war -C frontend/dist . -C $stage WEB-INF
    if ($LASTEXITCODE) { throw 'WAR build failed' }
    Get-Item target/evalia-ui.war
} finally {
    Pop-Location
}
