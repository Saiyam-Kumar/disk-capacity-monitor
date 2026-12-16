# Server Disk Capacity Monitor (Java)

## How to run
Needs only Java 11+ (JDK). Nothing else to install.

    javac *.java
    java Alerts disk_usage.csv rules.json

Run the tests:

    javac *.java && java TestRunner

## Files
- Alerts.java          main: read files, run rules, print alerts
- CsvReader.java       reads CSV, skips bad rows, sorts by date, removes duplicates
- JsonRulesReader.java tiny JSON parser (so no library is needed)
- RuleEngine.java      the 4 rule checks
- DiskRecord / Rule / Alert / Util   small helper classes
- TestRunner.java      32 tests (own mini framework, no JUnit)

## Decisions where the brief was unclear
- All rules fire once, on the day the condition BECOMES true (edge-triggered).
- daily_growth_gb: a missing calendar day breaks the streak.
- inode_divergence: needs a previous row below the gap, so a host that starts
  already diverged does not fire on row one.
- days_to_full: needs lookback_days + 1 rows; average = growth / real days between rows.
- Duplicate host+date: last row wins. Bad rows (wrong columns, bad date/number,
  total_gb <= 0, negative values) are skipped with a warning on stderr.
- Utilization is computed as used*100/total to avoid 84.9999 float errors at the threshold.

## How I used the assistant
(WRITE THIS YOURSELF: your prompts in brief, e.g. "asked which language to use",
"asked for simple Java with comments", "asked for edge-case tests".)

## What the assistant got wrong, and what I changed
(WRITE THIS YOURSELF, honestly and precisely. Ideas to check for real before you claim them:
 string sort of rule ids putting "10" before "2"; float rounding at exactly 85%;
 whether it re-fired every day instead of once; whether missing days broke the streak.)