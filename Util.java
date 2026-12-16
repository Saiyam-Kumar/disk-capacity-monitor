// Util = two tiny helper functions used by several files.
public class Util {

    // Print a number without ".0" when it is a whole number.
    // 85.0 -> "85"     85.5 -> "85.5"
    public static String fmt(double v) {
        if (v == Math.floor(v)) {
            return String.valueOf((long) v);
        }
        return String.valueOf(v);
    }

    // Compare two rule ids. Ids are strings like "1", "2", "10".
    // As plain strings "10" < "2" (wrong!), so we compare them as numbers
    // when possible. If an id is not a number we fall back to string compare.
    public static int compareIds(String a, String b) {
        try {
            return Double.compare(Double.parseDouble(a), Double.parseDouble(b));
        } catch (NumberFormatException e) {
            return a.compareTo(b);
        }
    }
}