import java.io.IOException;
import java.util.List;
import java.util.Map;

// Alerts = the program entry point (the "main" file).
// Usage:  java Alerts disk_usage.csv rules.json
// Steps:  1) read CSV  2) read rules  3) run the rules  4) print the alerts.
public class Alerts {

    public static void main(String[] args) {
        // We need exactly two arguments: the CSV path and the rules path.
        if (args.length != 2) {
            System.err.println("Usage: java Alerts <disk_usage.csv> <rules.json>");
            System.exit(1);
        }

        try {
            Map<String, List<DiskRecord>> data = CsvReader.read(args[0]);
            List<Rule> rules = JsonRulesReader.read(args[1]);

            List<Alert> alerts = RuleEngine.evaluateAll(data, rules);

            // One line per alert. Days with no alert print nothing.
            for (Alert alert : alerts) {
                System.out.println(alert);
            }
        } catch (IOException e) {
            // file not found / unreadable
            System.err.println("Error: cannot read file: " + e.getMessage());
            System.exit(1);
        } catch (IllegalArgumentException e) {
            // broken JSON
            System.err.println("Error: " + e.getMessage());
            System.exit(1);
        }
    }
}