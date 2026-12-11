#!/usr/bin/env sh
# Q-Guard POC - dependency auto-update (Linux / macOS / Jenkins agent)
#   1. bumps every version property of pom.xml to the latest stable release (no major upgrade)
#   2. runs the sanity check with the new versions
#   3. green -> keeps the new pom.xml / red -> restores the previous pom.xml
# Browser and driver need no update step: Selenium Manager resolves them at each run.
# Exit code: 0 = up to date or updated, 1 = update rejected (previous pom.xml restored).

cd "$(dirname "$0")/.." || exit 1

echo "=== 1/3 Looking for new versions"
sh ./mvnw -B -q versions:update-properties -DallowMajorUpdates=false -DgenerateBackupPoms=true || { echo "Version lookup failed."; exit 1; }

if [ ! -f pom.xml.versionsBackup ] || diff -q pom.xml.versionsBackup pom.xml >/dev/null; then
  rm -f pom.xml.versionsBackup
  echo "Already up to date."
  exit 0
fi
echo "New versions:"
diff pom.xml.versionsBackup pom.xml | grep '^>' | sed 's/^> */  /'

echo "=== 2/3 Sanity check with the new versions"
sh ./mvnw -B clean test -Dtest=SanityTest
sanity_exit=$?

echo "=== 3/3 Decision"
if [ "$sanity_exit" -eq 0 ]; then
  sh ./mvnw -B -q versions:commit
  echo "UPDATE KEPT: pom.xml updated (commit it to share it)."
  exit 0
fi
sh ./mvnw -B -q versions:revert
echo "UPDATE REJECTED: sanity check failed, previous pom.xml restored. See target/surefire-reports."
exit 1
