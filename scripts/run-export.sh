#!/usr/bin/env sh
# Q-Guard export run (macOS / Linux / Jenkins agent) - runs a test class exported by Q-Guard and
# prepared by qguard-watch/QGuardWatch.java (class placed in src/test/java).
#   1. sanity check against the application of the export (environment gate): stops here if it fails
#   2. the exported test class
#   3. HTML report: target/reports/surefire.html
# JUnit XML: target/export-reports/sanity and target/export-reports/run
# Exit code: 0 = all green, 1 = sanity failed, 2 = exported test failed (same codes as run.sh).
#
# Usage: sh scripts/run-export.sh <appUrl> <TestClass> [extra Maven arguments]

if [ "$#" -lt 2 ]; then
  echo "Usage: sh scripts/run-export.sh <appUrl> <TestClass> [Maven arguments]"
  exit 64
fi
app_url=$1
test_class=$2
shift 2
cd "$(dirname "$0")/.." || exit 1
reports=target/export-reports

save_reports() {
  mkdir -p "$reports/$1"
  if [ -d target/surefire-reports ]; then
    cp target/surefire-reports/*.xml "$reports/$1/" 2>/dev/null
    rm -rf target/surefire-reports
  fi
}

echo "=== 1/3 Sanity check ($app_url)"
sh ./mvnw -B clean test -Dtest=SanityTest "-Dbank.url=$app_url" "$@"
sanity_exit=$?
save_reports sanity
if [ "$sanity_exit" -ne 0 ]; then
  echo "SANITY FAILED: environment not ready, exported test not run."
  exit 1
fi

echo "=== 2/3 Exported test ($test_class)"
sh ./mvnw -B test "-Dtest=$test_class" -Dsurefire.failIfNoSpecifiedTests=false "$@"
tests_exit=$?
save_reports run

echo "=== 3/3 HTML report"
mkdir -p target/surefire-reports
cp "$reports"/sanity/*.xml "$reports"/run/*.xml target/surefire-reports/ 2>/dev/null
sh ./mvnw -B -q surefire-report:report-only
echo "Report: $(pwd)/target/reports/surefire.html"

[ "$tests_exit" -ne 0 ] && exit 2
exit 0
