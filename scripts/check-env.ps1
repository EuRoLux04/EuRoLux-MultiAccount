#Requires -Version 5.1
<#
.SYNOPSIS
	Checks that the toolchain required by EuRoLux MultiAccount is available.
.DESCRIPTION
	Read-only preflight: OS, JDK, Gradle wrapper, named-pipe support and free RAM.
	Exits with code 1 when a required check fails.
#>

$ErrorActionPreference = 'Stop'
$failed = $false

function Write-Check([string] $Name, [bool] $Ok, [string] $Detail) {
	$mark = if ($Ok) { '[ OK ]' } else { '[FAIL]' }
	if (-not $Ok) { $script:failed = $true }
	Write-Host ("{0} {1,-22} {2}" -f $mark, $Name, $Detail)
}

Write-Host "EuRoLux MultiAccount - environment check"
Write-Host ""

$os = [System.Environment]::OSVersion.Version
$isWindows = $IsWindows -or $env:OS -eq 'Windows_NT'
Write-Check 'Windows' $isWindows "$os (build $([System.Environment]::OSVersion.Version.Build))"

$javaHome = $env:JAVA_HOME
if ($javaHome -and (Test-Path (Join-Path $javaHome 'bin/java.exe'))) {
	$version = (& (Join-Path $javaHome 'bin/java.exe') -version 2>&1 | Select-Object -First 1).ToString()
	Write-Check 'JAVA_HOME' $true "$javaHome ($version)"
} else {
	$java = Get-Command java -ErrorAction SilentlyContinue
	Write-Check 'JAVA_HOME' $false "not set; java on PATH: $($java.Source)"
}

$wrapper = Join-Path (Split-Path -Parent $PSScriptRoot) 'gradlew.bat'
Write-Check 'Gradle wrapper' (Test-Path $wrapper) $wrapper

$pipeRoot = '\\.\pipe\'
$pipeProbe = "$pipeRoot" + 'eurolux-preflight-' + [guid]::NewGuid()
$pipeOk = $false
try {
	$pipe = [System.IO.Pipes.NamedPipeServerStream]::new(
		$pipeProbe, [System.IO.Pipes.PipeDirection]::InOut, 1,
		[System.IO.Pipes.PipeTransmissionMode]::Byte,
		[System.IO.Pipes.PipeOptions]::Asynchronous)
	$pipe.Dispose()
	$pipeOk = $true
} catch {
	$pipeOk = $false
}
Write-Check 'Named pipes' $pipeOk $pipeProbe

$ramGb = [math]::Round((Get-CimInstance Win32_ComputerSystem).TotalPhysicalMemory / 1GB, 1)
$ramHint = if ($ramGb -ge 32) { 'ok for 10-15 clients' } elseif ($ramGb -ge 16) { 'ok for ~6-8 clients' } else { 'below recommended' }
Write-Check 'Physical RAM' ($ramGb -ge 16) "$ramGb GB ($ramHint)"

Write-Host ""
if ($failed) {
	Write-Host "Result: FAILED - fix the [FAIL] items above."
	exit 1
}
Write-Host "Result: OK"
exit 0
