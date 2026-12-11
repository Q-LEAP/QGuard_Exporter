# Q-Guard POC - dependency auto-update (Windows)
#   1. bumps every version property of pom.xml to the latest stable release (no major upgrade)
#   2. runs the sanity check with the new versions
#   3. green -> keeps the new pom.xml / red -> restores the previous pom.xml
# Browser and driver need no update step: Selenium Manager resolves them at each run.
# Exit code: 0 = up to date or updated, 1 = update rejected (previous pom.xml restored).

$ErrorActionPreference = 'Stop'
Set-Location (Split-Path -Parent $PSScriptRoot)

Write-Host '=== 1/3 Looking for new versions'
& .\mvnw.cmd -B -q versions:update-properties '-DallowMajorUpdates=false' '-DgenerateBackupPoms=true'
if ($LASTEXITCODE -ne 0) { Write-Host 'Version lookup failed.' -ForegroundColor Red; exit 1 }

if (-not (Test-Path 'pom.xml.versionsBackup')) {
    Write-Host 'Already up to date.'
    exit 0
}
$changes = Compare-Object (Get-Content 'pom.xml.versionsBackup') (Get-Content 'pom.xml') |
    Where-Object { $_.SideIndicator -eq '=>' } | ForEach-Object { $_.InputObject.Trim() }
if (-not $changes) {
    Remove-Item 'pom.xml.versionsBackup'
    Write-Host 'Already up to date.'
    exit 0
}
Write-Host 'New versions:'
$changes | ForEach-Object { Write-Host "  $_" }

Write-Host '=== 2/3 Sanity check with the new versions'
& .\mvnw.cmd -B clean test '-Dtest=SanityTest'
$sanityExit = $LASTEXITCODE

Write-Host '=== 3/3 Decision'
if ($sanityExit -eq 0) {
    & .\mvnw.cmd -B -q versions:commit
    Write-Host 'UPDATE KEPT: pom.xml updated (commit it to share it).' -ForegroundColor Green
    exit 0
}
& .\mvnw.cmd -B -q versions:revert
Write-Host 'UPDATE REJECTED: sanity check failed, previous pom.xml restored. See target\surefire-reports.' -ForegroundColor Red
exit 1
