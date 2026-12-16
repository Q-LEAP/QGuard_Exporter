# Q-Guard export run (Windows) - runs a test class exported by Q-Guard and prepared by
# qguard-watch/QGuardWatch.java (class placed in src/test/java).
#   1. sanity check against the application of the export (environment gate): stops here if it fails
#   2. the exported test class
#   3. HTML report: target\reports\surefire.html
# JUnit XML: target\export-reports\sanity and target\export-reports\run
# Exit code: 0 = all green, 1 = sanity failed, 2 = exported test failed (same codes as run.ps1).
#
# Usage: scripts\run-export.ps1 <appUrl> <TestClass> [extra Maven arguments]

$ErrorActionPreference = 'Stop'
if ($args.Count -lt 2) {
    Write-Host 'Usage: scripts\run-export.ps1 <appUrl> <TestClass> [Maven arguments]'
    exit 64
}
$appUrl = $args[0]
$testClass = $args[1]
$mavenArgs = @($args | Select-Object -Skip 2)
Set-Location (Split-Path -Parent $PSScriptRoot)
$reports = 'target\export-reports'

function Save-Reports($name) {
    $dest = Join-Path $reports $name
    New-Item -ItemType Directory -Force $dest | Out-Null
    if (Test-Path 'target\surefire-reports') {
        Copy-Item 'target\surefire-reports\*.xml' $dest -ErrorAction SilentlyContinue
        Remove-Item 'target\surefire-reports' -Recurse -Force
    }
}

Write-Host "=== 1/3 Sanity check ($appUrl)"
& .\mvnw.cmd -B clean test '-Dtest=SanityTest' "-Dbank.url=$appUrl" @mavenArgs
$sanityExit = $LASTEXITCODE
Save-Reports 'sanity'
if ($sanityExit -ne 0) {
    Write-Host 'SANITY FAILED: environment not ready, exported test not run.' -ForegroundColor Red
    exit 1
}

Write-Host "=== 2/3 Exported test ($testClass)"
& .\mvnw.cmd -B test "-Dtest=$testClass" '-Dsurefire.failIfNoSpecifiedTests=false' @mavenArgs
$testsExit = $LASTEXITCODE
Save-Reports 'run'

Write-Host '=== 3/3 HTML report'
New-Item -ItemType Directory -Force 'target\surefire-reports' | Out-Null
Copy-Item "$reports\sanity\*.xml", "$reports\run\*.xml" 'target\surefire-reports' -ErrorAction SilentlyContinue
& .\mvnw.cmd -B -q surefire-report:report-only
Write-Host "Report: $(Join-Path (Get-Location) 'target\reports\surefire.html')"

if ($testsExit -ne 0) { exit 2 }
exit 0
