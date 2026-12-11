# Q-Guard POC - run (Windows)
#   1. sanity check (environment gate): stops here if it fails
#   2. end-to-end tests (*E2ETest)
#   3. HTML report: target\reports\surefire.html (JUnit XML in target\surefire-reports)
# Exit code: 0 = all green, 1 = sanity failed, 2 = at least one test failed.
#
# Extra arguments are passed to Maven, e.g.:  scripts\run.ps1 '-Dbrowser.headless=false'

$ErrorActionPreference = 'Stop'
$mavenArgs = $args
Set-Location (Split-Path -Parent $PSScriptRoot)

Write-Host '=== 1/3 Sanity check'
& .\mvnw.cmd -B clean test '-Dtest=SanityTest' @mavenArgs
if ($LASTEXITCODE -ne 0) {
    Write-Host 'SANITY FAILED: environment not ready, tests not run.' -ForegroundColor Red
    & .\mvnw.cmd -B -q surefire-report:report-only
    exit 1
}

Write-Host '=== 2/3 end-to-end tests (*E2ETest)'
& .\mvnw.cmd -B test @mavenArgs
$testsExit = $LASTEXITCODE

Write-Host '=== 3/3 HTML report'
& .\mvnw.cmd -B -q surefire-report:report-only
Write-Host "Report: $(Join-Path (Get-Location) 'target\reports\surefire.html')"

if ($testsExit -ne 0) { exit 2 }
exit 0
