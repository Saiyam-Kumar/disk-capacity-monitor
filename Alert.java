import java.time.LocalDate;

// Alert = ONE output line, e.g.
//   2026-09-03 1 db-prod-01 utilization_pct >= 85%
public class Alert {
    public final LocalDate date;   // day the alert fired
    public final String ruleId;    // id of the rule that fired
    public final String host;      // which server
    public final String message;   // text like "utilization_pct >= 85%"

    public Alert(LocalDate date, String ruleId, String host, String message) {
        this.date = date;
        this.ruleId = ruleId;
        this.host = host;
        this.message = message;
    }

    // toString decides how the alert is printed: date, rule id, host, message.
    @Override
    public String toString() {
        return date + " " + ruleId + " " + host + " " + message;
    }
}