import java.util.Map;

// Rule = ONE rule from rules.json.
// Every rule has id, host and type. The other fields (threshold_pct,
// streak_days, ...) differ per type, so we keep them in a Map (name -> value).
public class Rule {
    public final String id;
    public final String host;
    public final String type;
    private final Map<String, Object> fields;   // all the fields of the JSON object

    public Rule(String id, String host, String type, Map<String, Object> fields) {
        this.id = id;
        this.host = host;
        this.type = type;
        this.fields = fields;
    }

    // Get a required number, e.g. num("threshold_pct").
    // If it is missing or not a number we throw an error; the caller
    // catches it, prints a warning and skips only this rule.
    public double num(String key) {
        Object value = fields.get(key);
        if (!(value instanceof Double)) {
            throw new IllegalArgumentException("rule " + id + ": missing or non-numeric field '" + key + "'");
        }
        return (Double) value;
    }

    // Get an optional number. If it is missing we use the default value.
    public double numOr(String key, double defaultValue) {
        if (!fields.containsKey(key)) {
            return defaultValue;
        }
        return num(key);
    }
}