import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

// CsvReader reads the disk usage CSV and returns:
//     host name -> list of that host's records, sorted by date.
// Real data is messy, so bad rows are SKIPPED with a warning (on stderr)
// instead of crashing the whole program.
public class CsvReader {

    // Read the file from disk, then hand the lines to parse().
    // (Splitting it in two makes parse() easy to test without files.)
    public static Map<String, List<DiskRecord>> read(String path) throws IOException {
        List<String> lines = Files.readAllLines(Path.of(path));
        return parse(lines);
    }

    public static Map<String, List<DiskRecord>> parse(List<String> lines) {
        // For each host we use a TreeMap<date, record>.
        // A TreeMap keeps keys SORTED, so dates come out in order even if the
        // file is shuffled. And putting the same date twice REPLACES the old
        // one, so duplicates are handled automatically (last row wins).
        Map<String, TreeMap<LocalDate, DiskRecord>> byHost = new HashMap<>();

        for (int i = 0; i < lines.size(); i++) {
            int lineNo = i + 1;               // humans count lines from 1
            String line = lines.get(i);

            // Excel sometimes puts an invisible BOM character at file start. Remove it.
            if (i == 0 && line.startsWith("\uFEFF")) {
                line = line.substring(1);
            }
            line = line.trim();

            if (line.isEmpty()) continue;                          // skip blank lines
            if (line.toLowerCase().startsWith("date,")) continue;  // skip header line

            String[] parts = line.split(",", -1);   // -1 keeps empty fields at the end
            if (parts.length != 5) {
                System.err.println("Warning: line " + lineNo + " skipped (expected 5 columns): " + line);
                continue;
            }

            try {
                LocalDate date = LocalDate.parse(parts[0].trim());   // needs yyyy-mm-dd
                String host = parts[1].trim();
                double used = Double.parseDouble(parts[2].trim());
                double total = Double.parseDouble(parts[3].trim());
                double inode = Double.parseDouble(parts[4].trim());

                // Sanity checks. total_gb = 0 would divide by zero later.
                if (host.isEmpty()) throw new IllegalArgumentException("empty host");
                if (isBad(used) || isBad(total) || isBad(inode)) throw new IllegalArgumentException("NaN/Infinity");
                if (total <= 0) throw new IllegalArgumentException("total_gb must be > 0");
                if (used < 0) throw new IllegalArgumentException("used_gb is negative");
                if (inode < 0) throw new IllegalArgumentException("inode_pct is negative");

                TreeMap<LocalDate, DiskRecord> days = byHost.computeIfAbsent(host, h -> new TreeMap<>());
                if (days.containsKey(date)) {
                    System.err.println("Warning: line " + lineNo + " duplicates " + host + " " + date + " (last one wins)");
                }
                days.put(date, new DiskRecord(date, host, used, total, inode));

            } catch (DateTimeParseException | IllegalArgumentException e) {
                // NumberFormatException is a kind of IllegalArgumentException, so it lands here too.
                System.err.println("Warning: line " + lineNo + " skipped (" + e.getMessage() + "): " + line);
            }
        }

        // Convert each TreeMap into a plain sorted list for the rules to walk through.
        Map<String, List<DiskRecord>> result = new HashMap<>();
        for (Map.Entry<String, TreeMap<LocalDate, DiskRecord>> entry : byHost.entrySet()) {
            result.put(entry.getKey(), new ArrayList<>(entry.getValue().values()));
        }
        return result;
    }

    // true if the number is NaN ("not a number") or Infinity.
    private static boolean isBad(double v) {
        return Double.isNaN(v) || Double.isInfinite(v);
    }
}