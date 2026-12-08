param(
	[string]$JdkHome = $env:JAVA_HOME
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot

if (-not $JdkHome -and (Test-Path "$env:TEMP\jdk25\out\jdk-25.0.5.1+2")) {
	$JdkHome = "$env:TEMP\jdk25\out\jdk-25.0.5.1+2"
}

if ($JdkHome) {
	$env:JAVA_HOME = $JdkHome
	Write-Host "JAVA_HOME=$JdkHome"
}

Set-Location $root
& .\gradlew.bat :fabric-mod:build --console=plain --no-daemon