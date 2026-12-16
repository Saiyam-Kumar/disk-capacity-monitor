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
- Language & architecture selection: Discussed implementing the solution in zero-dependency Java 11+ (using only the JDK standard library, with a custom lightweight JSON parser instead of external JARs) and splitting responsibilities across small, focused classes (CsvReader, JsonRulesReader, RuleEngine, Alerts, and TestRunner).
- Clarifying ambiguous specification rules: Used the assistant to map out edge cases not explicitly defined in the prompt—such as edge-triggered alerts (firing once when a condition becomes true), breaking daily_growth_gb streaks on missing calendar days, requiring a prior baseline row for inode_divergence, and handling duplicate (host, date) entries.
- Generating edge-case CSV inputs & test coverage: Asked the assistant to generate an adversarial dataset (edge.csv) covering hysteresis boundaries, over-capacity disks (used_gb > total_gb), non-leap-year dates (2026-02-29), negative/zero values, duplicate rows, and extra columns, and verified the behavior against TestRunner.java.

## What the assistant got wrong, and what I changed
- String vs. numeric ordering of rule IDs: Initial alert sorting compared ruleId lexicographically, which would sort "10" before "2" on the same date. I ensured rule IDs are compared numerically when all characters are digits (falling back to lexicographical order only for non-numeric IDs).
- Floating-point precision at exact thresholds: Computing disk utilization as (used_gb / total_gb) * 100.0 can yield 84.99999999999999 for exact 85% cases and miss a >= 85 threshold check. I kept the calculation as (used_gb * 100.0) / total_gb so exact boundary values evaluate cleanly.
- Edge-triggered vs. level-triggered alerting: Generic threshold drafts tend to re-fire on every consecutive day a condition remains true. I enforced state tracking per rule—using an armed flag with strict < (threshold - hysteresis) re-arming for utilization_pct, exact streak == streak_days matching for daily_growth_gb, and previous-state checks (!prev) for days_to_full and inode_divergence—so each rule fires only on the day the condition transitions to true.
- Calendar gaps and days_to_full division: Instead of assuming consecutive array rows are consecutive calendar days, I explicitly checked dayDiff == 1 to break daily_growth_gb streaks on missing dates and used real calendar day spans (remaining * span <= max_days_left * delta) in days_to_full to avoid inflating growth rates across missing days or introducing division rounding errors.