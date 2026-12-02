package whatwedo.model;

import java.time.*;
import java.time.temporal.ChronoUnit;

public final class TargetGoal extends Activity {
  private final double total, progress;

  public TargetGoal(Details details, double total, double progress) {
    super(details);
    if (details.end() == null) throw new IllegalArgumentException("Target memerlukan deadline.");
    this.total = finite(total, 0.01, 100000, "Target jam");
    this.progress = finite(progress, 0, total, "Progres jam");
  }

  public double total() {
    return total;
  }

  public double progress() {
    return progress;
  }

  public LocalDate deadline() {
    return details().end();
  }

  public double remaining() {
    return total - progress;
  }

  public double dailyNeed(LocalDate asOf) {
    LocalDate from = asOf.isAfter(details().start()) ? asOf : details().start();
    return remaining() / Math.max(1, ChronoUnit.DAYS.between(from, deadline()) + 1);
  }

  public boolean occurs(LocalDate date) {
    return within(date);
  }

  public double load(LocalDate date, boolean peak) {
    return active() && within(date) ? dailyNeed(LocalDate.now()) : 0;
  }

  public double load(LocalDate date, boolean peak, LocalDate asOf) {
    return active() && within(date) && !date.isBefore(asOf) ? dailyNeed(asOf) : 0;
  }

  public double calculateWeeklyLoad(boolean peak) {
    return active() && !LocalDate.now().isAfter(deadline())
        ? Math.min(remaining(), 7 * dailyNeed(LocalDate.now()))
        : 0;
  }
}
