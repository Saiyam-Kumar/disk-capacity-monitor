import java.time.LocalDate;

// DiskRecord = ONE row of the CSV file (one host on one day).
// It is just a small box that holds data, plus one helper method.
public class DiskRecord {
    public final LocalDate date;   // the day of this snapshot
    public final String host;      // server name, e.g. "db-prod-01"
    public final double usedGb;    // how many GB are used
    public final double totalGb;   // disk size in GB
    public final double inodePct;  // inode usage in percent

    public DiskRecord(LocalDate date, String host, double usedGb, double totalGb, double inodePct) {
        this.date = date;
        this.host = host;
        this.usedGb = usedGb;
        this.totalGb = totalGb;
        this.inodePct = inodePct;
    }

    // Disk utilization in percent = used / total * 100.
    // I write "usedGb * 100.0 / totalGb" (multiply first) so that
    // 850 of 1000 gives exactly 85.0 and not 84.99999999.
    public double utilPct() {
        return usedGb * 100.0 / totalGb;
    }
}