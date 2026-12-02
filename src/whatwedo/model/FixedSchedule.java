package whatwedo.model;

import java.time.*;

public final class FixedSchedule extends Activity {
  private final LocalTime start, end;

  public FixedSchedule(Details details, LocalTime start, LocalTime end) {
    super(details);
    if (start.equals(end))
      throw new IllegalArgumentException("Jam mulai dan selesai harus berbeda.");
    this.start = start;
    this.end = end;
  }

  public LocalTime start() {
    return start;
  }

  public LocalTime end() {
    return end;
  }

  public LocalDateTime finish(LocalDate date) {
    return (end.isBefore(start) ? date.plusDays(1) : date).atTime(end);
  }

  public double load(LocalDate date, boolean peak) {
    if (!active()) return 0;
    double hours = 0;
    for (LocalDate d : java.util.List.of(date.minusDays(1), date)) {
      if (!occurs(d)) continue;
      LocalDateTime from = d.equals(date) ? d.atTime(start) : date.atStartOfDay();
      LocalDateTime to =
          finish(d).isAfter(date.plusDays(1).atStartOfDay())
              ? date.plusDays(1).atStartOfDay()
              : finish(d);
      hours += Math.max(0, Duration.between(from, to).toMinutes()) / 60.0;
    }
    return hours;
  }

  public double calculateWeeklyLoad(boolean peak) {
    return week(peak);
  }
}
