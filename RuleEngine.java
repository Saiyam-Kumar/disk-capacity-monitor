import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

// RuleEngine = the brain. For each rule it walks through ONE host's records
// (already sorted oldest -> newest) and collects the alerts.
//
// DECISIONS I made where the brief was not exact (also written in README):
//  * Rules that fire "once" (all four) are EDGE-triggered: they fire on the day
//    the condition becomes true, and not again until it became false first.
//  * daily_growth_gb needs CALENDAR-consecutive days. A missing day breaks the streak.
//  * inode_divergence needs a previous row that was below the gap, so a host that
//    starts already diverged does not fire on its first row.
//  * days_to_full needs lookback_days + 1 rows; the average growth is divided by the
//    real number of days between the two rows (same as lookback_days when no gaps).
public class RuleEngine {

    // Run every rule on its host's data and return all alerts sorted
    // by date, then by rule id.
    public static List<Alert> evaluateAll(Map<String, List<DiskRecord>> data, List<Rule> rules) {
        List<Alert> all = new ArrayList<>();

        for (Rule rule : rules) {
            List<DiskRecord> days = data.get(rule.host);
            if (days == null) {
                System.err.println("Warning: rule " + rule.id + " skipped, no data for host " + rule.host);
                continue;
            }
            try {
                all.addAll(evaluate(rule, days));
            } catch (IllegalArgumentException e) {
                // bad rule settings: skip only this rule, keep the others working
                System.err.println("Warning: " + e.getMessage());
            }
        }

        // Sort: first by date, then by rule id (numerically). The sort is stable.
        all.sort((a, b) -> {
            int byDate = a.date.compareTo(b.date);
            if (byDate != 0) return byDate;
            return Util.compareIds(a.ruleId, b.ruleId);
        });
        return all;
    }

    // Pick the right check for the rule type.
    public static List<Alert> evaluate(Rule rule, List<DiskRecord> days) {
        switch (rule.type) {
            case "utilization_pct":  return checkUtilization(rule, days);
            case "daily_growth_gb":  return checkDailyGrowth(rule, days);
            case "days_to_full":     return checkDaysToFull(rule, days);
            case "inode_divergence": return checkInodeDivergence(rule, days);
            default:
                System.err.println("Warning: rule " + rule.id + " has unknown type '" + rule.type + "', skipped");
                return new ArrayList<>();
        }
    }

    // ------------------------------------------------------------------
    // RULE 1: utilization_pct
    // Fire when used/total*100 >= threshold. Then stay silent until the usage
    // falls STRICTLY below (threshold - hysteresis). That is "re-arming".
    // ------------------------------------------------------------------
    private static List<Alert> checkUtilization(Rule rule, List<DiskRecord> days) {
        double threshold = rule.num("threshold_pct");
        double hysteresis = rule.numOr("hysteresis_pct", 0);   // optional, default 0

        List<Alert> alerts = new ArrayList<>();
        boolean armed = true;   // armed = allowed to fire

        for (DiskRecord day : days) {
            double util = day.utilPct();
            if (armed && util >= threshold) {
                alerts.add(new Alert(day.date, rule.id, rule.host,
                        "utilization_pct >= " + Util.fmt(threshold) + "%"));
                armed = false;                       // now wait for it to drop
            } else if (!armed && util < threshold - hysteresis) {
                armed = true;                        // dropped enough: allow firing again
            }
        }
        return alerts;
    }

    // ------------------------------------------------------------------
    // RULE 2: daily_growth_gb
    // Count how many days IN A ROW the disk grew by >= min_delta_gb.
    // Fire on the day the count reaches streak_days (so only once per streak).
    // ------------------------------------------------------------------
    private static List<Alert> checkDailyGrowth(Rule rule, List<DiskRecord> days) {
        double minDelta = rule.num("min_delta_gb");
        int streakDays = (int) rule.num("streak_days");
        if (streakDays < 1) {
            throw new IllegalArgumentException("rule " + rule.id + ": streak_days must be >= 1");
        }

        List<Alert> alerts = new ArrayList<>();
        int streak = 0;   // current run of big-growth days

        for (int i = 1; i < days.size(); i++) {
            DiskRecord prev = days.get(i - 1);
            DiskRecord cur = days.get(i);

            // The two rows must be exactly one calendar day apart, else it is not a "daily" increase.
            boolean nextDay = prev.date.plusDays(1).equals(cur.date);
            boolean bigGrowth = nextDay && (cur.usedGb - prev.usedGb >= minDelta);

            if (bigGrowth) {
                streak++;
            } else {
                streak = 0;   // streak broken (small growth, shrink, or missing day)
            }

            // "==" (not ">=") means: fire only on the day the streak is reached,
            // not on every later day of the same streak.
            if (streak == streakDays) {
                alerts.add(new Alert(cur.date, rule.id, rule.host,
                        "daily_growth_gb >= " + Util.fmt(minDelta) + "GB (" + streakDays + "d)"));
            }
        }
        return alerts;
    }

    // ------------------------------------------------------------------
    // RULE 3: days_to_full
    // avg daily growth = (used today - used lookback_days ago) / days between them
    // days left        = remaining GB / avg daily growth
    // Fire when days left <= max_days_left, only if growth > 0, only on the
    // first day the condition becomes true.
    // ------------------------------------------------------------------
    private static List<Alert> checkDaysToFull(Rule rule, List<DiskRecord> days) {
        int lookback = (int) rule.num("lookback_days");
        double maxDaysLeft = rule.num("max_days_left");
        if (lookback < 1) {
            throw new IllegalArgumentException("rule " + rule.id + ": lookback_days must be >= 1");
        }

        List<Alert> alerts = new ArrayList<>();
        boolean wasTrue = false;   // was the condition true on the previous day?

        // The first day we can judge is index "lookback" (we need rows i-lookback ... i).
        for (int i = lookback; i < days.size(); i++) {
            DiskRecord today = days.get(i);
            DiskRecord start = days.get(i - lookback);

            long span = ChronoUnit.DAYS.between(start.date, today.date);  // real days between them
            double growth = today.usedGb - start.usedGb;                  // total GB added in that time

            boolean condition = false;
            if (growth > 0) {
                double remaining = today.totalGb - today.usedGb;
                // We want: remaining / (growth / span) <= maxDaysLeft
                // Multiply both sides to avoid dividing:
                //          remaining * span <= maxDaysLeft * growth
                condition = remaining * span <= maxDaysLeft * growth;
            }

            if (condition && !wasTrue) {
                alerts.add(new Alert(today.date, rule.id, rule.host,
                        "days_to_full <= " + Util.fmt(maxDaysLeft) + "d (" + lookback + "d)"));
            }
            wasTrue = condition;
        }
        return alerts;
    }

    // ------------------------------------------------------------------
    // RULE 4: inode_divergence
    // gap = inode_pct - disk utilization. Fire on the first day gap >= min_gap_pct
    // when the previous day's gap was below min_gap_pct.
    // ------------------------------------------------------------------
    private static List<Alert> checkInodeDivergence(Rule rule, List<DiskRecord> days) {
        double minGap = rule.num("min_gap_pct");

        List<Alert> alerts = new ArrayList<>();
        for (int i = 1; i < days.size(); i++) {
            DiskRecord prev = days.get(i - 1);
            DiskRecord cur = days.get(i);

            double prevGap = prev.inodePct - prev.utilPct();
            double curGap = cur.inodePct - cur.utilPct();

            if (curGap >= minGap && prevGap < minGap) {
                alerts.add(new Alert(cur.date, rule.id, rule.host,
                        "inode_divergence >= " + Util.fmt(minGap) + "%"));
            }
        }
        return alerts;
    }
}