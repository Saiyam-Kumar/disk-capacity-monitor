import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

// TestRunner = our own tiny test framework (no JUnit, so nothing to install).
// Run with:  java TestRunner
// Each test builds a small CSV + rules, runs the tool, and compares the output
// lines with what we EXPECT. Warnings on stderr are normal for the "bad data" tests.
public class TestRunner {
    static int passed = 0;
    static int failed = 0;

    // ---------- helpers ----------

    // Compare expected and actual; print PASS or FAIL.
    static void check(String name, Object expected, Object actual) {
        if (expected.equals(actual)) {
            passed++;
            System.out.println("PASS  " + name);
        } else {
            failed++;
            System.out.println("FAIL  " + name + "\n      expected: " + expected + "\n      actual:   " + actual);
        }
    }

    // Make one CSV row text.
    static String r(String date, String host, double used, double total, double inode) {
        return String.join(",", date, host, String.valueOf(used), String.valueOf(total), String.valueOf(inode));
    }

    // Join CSV rows, adding the header line first.
    static String csv(String... rows) {
        return "date,host,used_gb,total_gb,inode_pct\n" + String.join("\n", rows);
    }

    // Join rule objects into a JSON list. We write ' instead of " to keep tests readable.
    static String rules(String... objs) {
        return ("[" + String.join(",", objs) + "]").replace('\'', '"');
    }

    // Run the whole tool on text and return the output lines.
    static List<String> run(String csvText, String rulesText) {
        Map<String, List<DiskRecord>> data = CsvReader.parse(Arrays.asList(csvText.split("\n")));
        List<Rule> ruleList = JsonRulesReader.parse(rulesText);
        List<String> out = new ArrayList<>();
        for (Alert a : RuleEngine.evaluateAll(data, ruleList)) out.add(a.toString());
        return out;
    }

    // ---------- tests ----------

    public static void main(String[] args) {
        String util85 = "{'id':'1','host':'h','type':'utilization_pct','threshold_pct':85,'hysteresis_pct':3}";

        // --- Rule 1: utilization_pct ---
        check("util: fires when >= threshold (brief example)",
                List.of("2026-09-03 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-01", "h", 740, 1000, 62), r("2026-09-02", "h", 790, 1000, 64),
                        r("2026-09-03", "h", 865, 1000, 66.5)), rules(util85)));

        check("util: exactly 85.0% counts as >= (no float error)",
                List.of("2026-09-01 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-01", "h", 850, 1000, 10)), rules(util85)));

        check("util: just below threshold does not fire",
                List.of(),
                run(csv(r("2026-09-01", "h", 849, 1000, 10)), rules(util85)));

        check("util: hysteresis blocks re-fire, then re-arms below 82%",
                List.of("2026-09-01 1 h utilization_pct >= 85%", "2026-09-05 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-01", "h", 860, 1000, 1),   // fires
                        r("2026-09-02", "h", 840, 1000, 1),   // 84%: not below 82, still disarmed
                        r("2026-09-03", "h", 900, 1000, 1),   // 90%: no fire
                        r("2026-09-04", "h", 810, 1000, 1),   // 81%: strictly below 82 -> re-armed
                        r("2026-09-05", "h", 860, 1000, 1)),  // fires again
                        rules(util85)));

        check("util: exactly 82.0% does NOT re-arm (must be strictly below)",
                List.of("2026-09-01 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-01", "h", 860, 1000, 1), r("2026-09-02", "h", 820, 1000, 1),
                        r("2026-09-03", "h", 860, 1000, 1)), rules(util85)));

        // --- Rule 2: daily_growth_gb ---
        String growth = "{'id':'2','host':'h','type':'daily_growth_gb','min_delta_gb':40,'streak_days':2}";

        check("growth: fires once when streak reaches 2, not every day after",
                List.of("2026-09-03 2 h daily_growth_gb >= 40GB (2d)"),
                run(csv(r("2026-09-01", "h", 100, 1000, 1), r("2026-09-02", "h", 145, 1000, 1),
                        r("2026-09-03", "h", 190, 1000, 1), r("2026-09-04", "h", 235, 1000, 1)), rules(growth)));

        check("growth: streak resets, then fires again for a new streak",
                List.of("2026-09-03 2 h daily_growth_gb >= 40GB (2d)", "2026-09-06 2 h daily_growth_gb >= 40GB (2d)"),
                run(csv(r("2026-09-01", "h", 100, 1000, 1), r("2026-09-02", "h", 145, 1000, 1),
                        r("2026-09-03", "h", 190, 1000, 1), r("2026-09-04", "h", 195, 1000, 1),
                        r("2026-09-05", "h", 240, 1000, 1), r("2026-09-06", "h", 285, 1000, 1)), rules(growth)));

        check("growth: missing day breaks the streak",
                List.of(),
                run(csv(r("2026-09-01", "h", 100, 1000, 1), r("2026-09-02", "h", 145, 1000, 1),
                        r("2026-09-04", "h", 190, 1000, 1)), rules(growth)));

        check("growth: delta of exactly 40 counts (>=)",
                List.of("2026-09-03 2 h daily_growth_gb >= 40GB (2d)"),
                run(csv(r("2026-09-01", "h", 100, 1000, 1), r("2026-09-02", "h", 140, 1000, 1),
                        r("2026-09-03", "h", 180, 1000, 1)), rules(growth)));

        // --- Rule 3: days_to_full ---
        String dtf = "{'id':'3','host':'h','type':'days_to_full','lookback_days':2,'max_days_left':5}";

        check("days_to_full: fires on first day, not again while still true",
                List.of("2026-09-03 3 h days_to_full <= 5d (2d)"),
                run(csv(r("2026-09-01", "h", 700, 1000, 1), r("2026-09-02", "h", 800, 1000, 1),
                        r("2026-09-03", "h", 900, 1000, 1), r("2026-09-04", "h", 950, 1000, 1)), rules(dtf)));

        check("days_to_full: flat usage (growth = 0) never fires",
                List.of(),
                run(csv(r("2026-09-01", "h", 990, 1000, 1), r("2026-09-02", "h", 990, 1000, 1),
                        r("2026-09-03", "h", 990, 1000, 1)), rules(dtf)));

        check("days_to_full: shrinking usage never fires",
                List.of(),
                run(csv(r("2026-09-01", "h", 990, 1000, 1), r("2026-09-02", "h", 900, 1000, 1),
                        r("2026-09-03", "h", 800, 1000, 1)), rules(dtf)));

        check("days_to_full: not enough history (needs lookback+1 rows)",
                List.of(),
                run(csv(r("2026-09-01", "h", 900, 1000, 1), r("2026-09-02", "h", 990, 1000, 1)), rules(dtf)));

        check("days_to_full: far from full does not fire",
                List.of(),
                run(csv(r("2026-09-01", "h", 100, 1000, 1), r("2026-09-02", "h", 110, 1000, 1),
                        r("2026-09-03", "h", 120, 1000, 1)), rules(dtf)));

        // --- Rule 4: inode_divergence ---
        String inode = "{'id':'4','host':'h','type':'inode_divergence','min_gap_pct':25}";

        check("inode: fires the day gap reaches 25 after being below",
                List.of("2026-09-02 4 h inode_divergence >= 25%"),
                run(csv(r("2026-09-01", "h", 250, 500, 50), r("2026-09-02", "h", 250, 500, 80),
                        r("2026-09-03", "h", 250, 500, 85)), rules(inode)));

        check("inode: already diverged on the first row does not fire",
                List.of(),
                run(csv(r("2026-09-01", "h", 250, 500, 90), r("2026-09-02", "h", 250, 500, 90)), rules(inode)));

        check("inode: fires again after gap dropped below and rose again",
                List.of("2026-09-02 4 h inode_divergence >= 25%", "2026-09-04 4 h inode_divergence >= 25%"),
                run(csv(r("2026-09-01", "h", 250, 500, 50), r("2026-09-02", "h", 250, 500, 80),
                        r("2026-09-03", "h", 250, 500, 60), r("2026-09-04", "h", 250, 500, 80)), rules(inode)));

        // --- Real-data problems ---
        check("data: rows out of order are sorted by date first",
                List.of("2026-09-01 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-03", "h", 860, 1000, 1), r("2026-09-01", "h", 860, 1000, 1),
                        r("2026-09-02", "h", 840, 1000, 1)), rules(util85)));

        check("data: duplicate host+date, last row wins",
                List.of(),
                run(csv(r("2026-09-01", "h", 900, 1000, 1), r("2026-09-01", "h", 100, 1000, 1)), rules(util85)));

        check("data: bad rows (garbage, total=0, bad date, non-number) are skipped, good rows still work",
                List.of("2026-09-01 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-01", "h", 900, 1000, 1), "garbage",
                        "2026-09-02,h,100,0,10", "2026-13-45,h,100,1000,10", "2026-09-03,h,abc,1000,10"),
                        rules(util85)));

        check("data: BOM at the start of the file and extra blank lines are tolerated",
                List.of("2026-09-01 1 h utilization_pct >= 85%"),
                run("\uFEFFdate,host,used_gb,total_gb,inode_pct\n\n" + r("2026-09-01", "h", 900, 1000, 1) + "\n\n",
                        rules(util85)));

        check("data: rule for a host with no data does not crash",
                List.of(),
                run(csv(r("2026-09-01", "other", 900, 1000, 1)), rules(util85)));

        check("data: a rule host only sees its own host's rows",
                List.of(),
                run(csv(r("2026-09-01", "h", 100, 1000, 1), r("2026-09-01", "other", 999, 1000, 1)), rules(util85)));

        // --- Rules problems ---
        check("rules: unknown type and missing field skip only that rule",
                List.of("2026-09-01 1 h utilization_pct >= 85%"),
                run(csv(r("2026-09-01", "h", 900, 1000, 1)),
                        rules(util85, "{'id':'7','host':'h','type':'mystery'}",
                                "{'id':'8','host':'h','type':'daily_growth_gb'}")));

        check("rules: no rules -> no output",
                List.of(),
                run(csv(r("2026-09-01", "h", 900, 1000, 1)), "[]"));

        // --- Output order ---
        check("order: same day -> sorted by rule id numerically (2 before 10)",
                List.of("2026-09-01 2 h utilization_pct >= 50%", "2026-09-01 10 h utilization_pct >= 60%"),
                run(csv(r("2026-09-01", "h", 900, 1000, 1)),
                        rules("{'id':'10','host':'h','type':'utilization_pct','threshold_pct':60}",
                                "{'id':'2','host':'h','type':'utilization_pct','threshold_pct':50}")));

        check("order: sorted by date first, then rule id",
                List.of("2026-09-01 5 a utilization_pct >= 50%", "2026-09-02 1 b utilization_pct >= 50%"),
                run(csv(r("2026-09-02", "b", 900, 1000, 1), r("2026-09-01", "a", 900, 1000, 1)),
                        rules("{'id':'1','host':'b','type':'utilization_pct','threshold_pct':50}",
                                "{'id':'5','host':'a','type':'utilization_pct','threshold_pct':50}")));

        // --- JSON parser and formatting ---
        List<Rule> parsed = JsonRulesReader.parse(
                "[\n {\"id\": \"1\", \"host\": \"db-prod-01\", \"type\":\n \"utilization_pct\",\n \"threshold_pct\": 85, \"hysteresis_pct\": 3},\n"
                + " {\"id\": \"3\", \"host\": \"db-prod-01\", \"type\": \"days_to_full\",\n \"lookback_days\": 4, \"max_days_left\": 5}\n]");
        check("json: brief's multi-line format parses (2 rules)", 2, parsed.size());
        check("json: number field read correctly", 4.0, parsed.get(1).num("lookback_days"));

        boolean threw = false;
        try {
            JsonRulesReader.parse("[{\"id\": \"1\", ");
        } catch (IllegalArgumentException e) {
            threw = true;
        }
        check("json: broken JSON gives a clear error instead of garbage", true, threw);

        check("fmt: whole number has no .0", "85", Util.fmt(85.0));
        check("fmt: decimal kept", "85.5", Util.fmt(85.5));

        System.out.println("\n" + passed + " passed, " + failed + " failed");
        if (failed > 0) System.exit(1);
    }
}