package whatwedo.model;
import java.time.*;

public final class DynamicActivity extends Activity {
    private final double base, uncertainty, progress;
    private final LocalDate deadline;
    public DynamicActivity(Details details, double base, double uncertainty, double progress, LocalDate deadline) {
        super(details);
        this.base = finite(base, 0.01, 100000, "Estimasi jam");
        this.uncertainty = finite(uncertainty, 0.1, 0.5, "Faktor ketidakpastian");
        this.progress = finite(progress, 0, base, "Progres jam");
        if (deadline != null && deadline.isBefore(details.start())) throw new IllegalArgumentException("Deadline mendahului tanggal mulai.");
        if (details.rule().frequency() != Frequency.OneTime && progress != 0)
            throw new IllegalArgumentException("Gunakan status selesai per tanggal untuk aktivitas berulang.");
        this.deadline = deadline;
    }
    public double base() { return base; }
    public double uncertainty() { return uncertainty; }
    public double progress() { return progress; }
    public LocalDate deadline() { return deadline; }
    public double load(LocalDate date, boolean peak) {
        if (!active() || !occurs(date) || completed().contains(date)) return 0;
        return (base - progress) * (1 + uncertainty) * (peak ? 1.3 : 1);
    }
    public double calculateWeeklyLoad(boolean peak) { return week(peak); }
}
