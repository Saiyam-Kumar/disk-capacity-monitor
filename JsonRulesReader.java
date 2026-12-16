import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Java has no built-in JSON reader, and we want "nothing to install".
// So this is a TINY JSON parser that only understands what rules.json needs:
//     a list [ ... ] of objects { ... } with string and number values.
// It reads the text character by character using the position "pos".
public class JsonRulesReader {
    private final String text;   // the whole JSON text
    private int pos = 0;         // index of the character we are looking at now

    private JsonRulesReader(String text) {
        this.text = text;
    }

    public static List<Rule> read(String path) throws IOException {
        return parse(Files.readString(Path.of(path)));
    }

    public static List<Rule> parse(String text) {
        if (text.startsWith("\uFEFF")) text = text.substring(1);   // remove BOM
        return new JsonRulesReader(text).parseRuleList();
    }

    // ---------- level 1: the list of rules ----------
    private List<Rule> parseRuleList() {
        List<Rule> rules = new ArrayList<>();
        skipSpaces();
        expect('[');
        skipSpaces();
        if (peek() == ']') {          // empty list "[]"
            pos++;
            return rules;
        }
        while (true) {
            Map<String, Object> obj = parseObject();
            Rule rule = buildRule(obj);
            if (rule != null) rules.add(rule);
            skipSpaces();
            if (peek() == ',') {      // more rules follow
                pos++;
            } else {
                expect(']');          // otherwise the list must end here
                break;
            }
        }
        return rules;
    }

    // Turn a parsed object into a Rule. If id/host/type is missing, warn and skip it.
    private Rule buildRule(Map<String, Object> obj) {
        String id = asText(obj.get("id"));
        String host = asText(obj.get("host"));
        String type = asText(obj.get("type"));
        if (id == null || host == null || type == null) {
            System.err.println("Warning: rule skipped, it needs id, host and type: " + obj);
            return null;
        }
        return new Rule(id, host, type, obj);
    }

    // Ids might be written as "1" (string) or 1 (number). Accept both as text.
    private String asText(Object value) {
        if (value instanceof String) return (String) value;
        if (value instanceof Double) return Util.fmt((Double) value);
        return null;
    }

    // ---------- level 2: one { ... } object ----------
    private Map<String, Object> parseObject() {
        Map<String, Object> map = new HashMap<>();
        skipSpaces();
        expect('{');
        skipSpaces();
        if (peek() == '}') {          // empty object "{}"
            pos++;
            return map;
        }
        while (true) {
            skipSpaces();
            String key = parseString();
            skipSpaces();
            expect(':');
            Object value = parseValue();
            map.put(key, value);
            skipSpaces();
            if (peek() == ',') {
                pos++;
            } else {
                expect('}');
                break;
            }
        }
        return map;
    }

    // ---------- level 3: one value (string, number, or true/false/null) ----------
    private Object parseValue() {
        skipSpaces();
        char c = peek();
        if (c == '"') return parseString();
        if (c == '-' || Character.isDigit(c)) return parseNumber();
        // true / false / null: read the letters and keep them as text (we never use them)
        int start = pos;
        while (pos < text.length() && Character.isLetter(text.charAt(pos))) pos++;
        if (start == pos) throw error("unexpected character '" + c + "'");
        return text.substring(start, pos);
    }

    private String parseString() {
        expect('"');
        StringBuilder sb = new StringBuilder();
        while (pos < text.length() && text.charAt(pos) != '"') {
            char c = text.charAt(pos++);
            if (c == '\\') {                       // escape such as \" or \n
                char next = text.charAt(pos++);
                if (next == 'n') sb.append('\n');
                else if (next == 't') sb.append('\t');
                else sb.append(next);              // \" \\ \/ -> the character itself
            } else {
                sb.append(c);
            }
        }
        expect('"');                               // closing quote
        return sb.toString();
    }

    private Double parseNumber() {
        int start = pos;
        while (pos < text.length() && "+-0123456789.eE".indexOf(text.charAt(pos)) >= 0) pos++;
        try {
            return Double.parseDouble(text.substring(start, pos));
        } catch (NumberFormatException e) {
            throw error("bad number '" + text.substring(start, pos) + "'");
        }
    }

    // ---------- tiny helpers ----------
    private void skipSpaces() {
        while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) pos++;
    }

    // Look at the current character without moving. Returns 0 at end of text.
    private char peek() {
        return pos < text.length() ? text.charAt(pos) : 0;
    }

    // The current character MUST be 'c'. Move past it, or fail with an error.
    private void expect(char c) {
        if (peek() != c) throw error("expected '" + c + "'");
        pos++;
    }

    private IllegalArgumentException error(String message) {
        return new IllegalArgumentException("Invalid rules JSON at position " + pos + ": " + message);
    }
}