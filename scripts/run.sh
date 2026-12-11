#!/usr/bin/env sh
# Q-Guard POC - run (Linux / macOS / Jenkins agent)
#   1. sanity check (environment gate): stops here if it fails
#   2. end-to-end tests (*E2ETest)
#   3. HTML report: target/reports/surefire.html (JUnit XML in target/surefire-reports)
# Exit code: 0 = all green, 1 = sanity failed, 2 = at least one test failed.

cd "$(dirname "$0")/.." || exit 1

echo "=== 1/3 Sanity check"
if ! ./mvnw -B clean test -Dtest=SanityTest; then
  echo "SANITY FAILED: environment not ready, tests not run."
  ./mvnw -B -q surefire-report:report-only
  exit 1
fi

echo "=== 2/3 end-to-end tests (*E2ETest)"
./mvnw -B test
tests_exit=$?

echo "=== 3/3 HTML report"
./mvnw -B -q surefire-report:report-only
echo "Report: $(pwd)/target/reports/surefire.html"

[ "$tests_exit" -ne 0 ] && exit 2
exit 0
