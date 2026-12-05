param(
	[Parameter(ValueFromRemainingArguments = $true)]
	[string[]] $Tasks
)

$ErrorActionPreference = 'Stop'
$root = Split-Path -Parent $PSScriptRoot

# Loom 1.19 on this machine is built against JDK 25, while the modules target Java 21.
$jdk25 = Join-Path $env:TEMP 'jdk25/out/jdk-25.0.5.1+2'
if (Test-Path (Join-Path $jdk25 'bin/java.exe')) {
	$env:JAVA_HOME = $jdk25
}

if (-not $Tasks -or $Tasks.Count -eq 0) {
	$Tasks = @('build')
}

& (Join-Path $root 'gradlew.bat') @Tasks
exit $LASTEXITCODE
