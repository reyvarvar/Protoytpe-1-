package whatwedo.engine;

import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import whatwedo.model.*;

public final class SimulationEngine {
  private SimulationEngine() {}

  public record Span(LocalDateTime start, LocalDateTime end) {
    public Span {
      if (!end.isAfter(start)) throw new IllegalArgumentException("Interval waktu harus positif.");
    }

    public long minutes() {
      return Duration.between(start, end).toMinutes();
    }

    public boolean overlaps(Span b) {
      return start.isBefore(b.end) && b.start.isBefore(end);
    }

    public Span intersect(Span b) {
      if (!overlaps(b)) return null;
      return new Span(start.isAfter(b.start) ? start : b.start, end.isBefore(b.end) ? end : b.end);
    }
  }

  public record Window(LocalTime start, LocalTime end) {
    public Window {
      if (!start.isBefore(end))
        throw new IllegalArgumentException("Interval produktif harus berada dalam satu hari.");
    }

    public String toString() {
      return start + "-" + end;
    }
  }

  public record Capacity(List<Window> windows, double sleep, double personal, double planned) {
    public Capacity {
      windows = windows.stream().sorted(Comparator.comparing(Window::start)).toList();
      long minutes = 0;
      for (int i = 0; i < windows.size(); i++) {
        Window w = windows.get(i);
        if (i > 0 && windows.get(i - 1).end.isAfter(w.start))
          throw new IllegalArgumentException("Interval produktif bertumpuk.");
        minutes += Duration.between(w.start, w.end).toMinutes();
      }
      Activity.finite(sleep, 0, 24, "Tidur");
      Activity.finite(personal, 0, 24 - sleep, "Kebutuhan pribadi");
      Activity.finite(
          planned, 1.0 / 60, Math.min(24 - sleep - personal, minutes / 60.0), "Kapasitas harian");
    }

    public static Capacity defaults() {
      return new Capacity(
          List.of(
              new Window(LocalTime.of(7, 0), LocalTime.NOON),
              new Window(LocalTime.of(13, 0), LocalTime.of(18, 0)),
              new Window(LocalTime.of(19, 0), LocalTime.of(23, 0))),
          7,
          3,
          14);
    }
  }

  public record Session(UUID parent, LocalDate occurrence, Span span) {}

  public static final class Profile {
    public final List<Activity> activities = new ArrayList<>();
    public final List<Session> sessions = new ArrayList<>();
    public Capacity capacity = Capacity.defaults();

    public Activity find(UUID id) {
      return activities.stream().filter(a -> a.id().equals(id)).findFirst().orElseThrow();
    }

    public void remove(Activity a) {
      activities.remove(a);
      sessions.removeIf(s -> s.parent.equals(a.id()));
    }
  }

  public record Event(Activity activity, LocalDate occurrence, Span span) {}

  public static List<Event> events(Profile p, LocalDate day) {
    List<Event> events = new ArrayList<>();
    Span today = new Span(day.atStartOfDay(), day.plusDays(1).atStartOfDay());
    for (Activity a : p.activities) {
      if (!a.active() || !(a instanceof FixedSchedule f)) continue;
      for (LocalDate d : List.of(day.minusDays(1), day)) {
        Span span = new Span(d.atTime(f.start()), f.finish(d));
        if (f.occurs(d) && today.overlaps(span)) events.add(new Event(a, d, span));
      }
    }
    for (Session s : p.sessions) {
      if (!today.overlaps(s.span)) continue;
      Activity a = p.find(s.parent);
      if (a.active()) events.add(new Event(a, s.occurrence, s.span));
    }
    events.sort(Comparator.comparing(e -> e.span.start));
    return events;
  }

  public static List<String> conflicts(List<Event> events) {
    List<String> result = new ArrayList<>();
    for (int i = 0; i < events.size(); i++) {
      Event a = events.get(i);
      for (Event b : events.subList(i + 1, events.size())) {
        Span overlap = a.span.intersect(b.span);
        if (overlap != null)
          result.add(
              a.activity.name()
                  + " / "
                  + b.activity.name()
                  + " · "
                  + overlap.start
                  + " – "
                  + overlap.end.toLocalTime());
      }
    }
    return result;
  }

  public static List<Span> subtract(List<Span> windows, List<Span> occupied) {
    var sorted = occupied.stream().sorted(Comparator.comparing(Span::start)).toList();
    List<Span> free = new ArrayList<>();
    for (Span window : windows) {
      LocalDateTime cursor = window.start;
      for (Span busy : sorted) {
        Span clip = window.intersect(busy);
        if (clip == null) continue;
        if (cursor.isBefore(clip.start)) free.add(new Span(cursor, clip.start));
        if (cursor.isBefore(clip.end)) cursor = clip.end;
      }
      if (cursor.isBefore(window.end)) free.add(new Span(cursor, window.end));
    }
    return free;
  }

  public record Day(List<Event> events, List<Span> slots, long productive, long occupied) {
    public long free() {
      return slots.stream().mapToLong(Span::minutes).sum();
    }
  }

  public static Day day(Profile p, LocalDateTime now) {
    LocalDate date = now.toLocalDate();
    List<Event> events = events(p, date);
    List<Span> windows =
        p.capacity.windows.stream()
            .map(w -> new Span(date.atTime(w.start), date.atTime(w.end)))
            .toList();
    List<Span> open = subtract(windows, events.stream().map(Event::span).toList());
    long total = minutes(windows), busy = total - minutes(open);
    LocalDateTime cursor = now.truncatedTo(ChronoUnit.MINUTES);
    if (cursor.isBefore(now)) cursor = cursor.plusMinutes(1);
    if (!cursor.toLocalDate().equals(date)) return new Day(events, List.of(), 0, 0);
    Span rest = new Span(cursor, date.plusDays(1).atStartOfDay());
    var remaining = windows.stream().map(w -> w.intersect(rest)).filter(Objects::nonNull).toList();
    var available = open.stream().map(w -> w.intersect(rest)).filter(Objects::nonNull).toList();
    long budget = Math.max(0, Math.round(60 * p.capacity.planned) - busy);
    return new Day(
        events,
        take(available, budget, true),
        minutes(remaining),
        minutes(remaining) - minutes(available));
  }

  public static long minutes(List<Span> spans) {
    return spans.stream().mapToLong(Span::minutes).sum();
  }

  private static List<Span> take(List<Span> slots, long needed, boolean split) {
    List<Span> used = new ArrayList<>();
    for (Span slot : slots) {
      if (needed <= 0) break;
      if (!split && slot.minutes() < needed) continue;
      long length = Math.min(needed, slot.minutes());
      if (length > 0) used.add(new Span(slot.start, slot.start.plusMinutes(length)));
      needed -= length;
    }
    return used;
  }

  public record Fit(List<Span> slots, long missing, String status) {}

  public static Fit fit(
      Profile p, LocalDateTime from, LocalDate deadline, long duration, boolean split) {
    if (duration <= 0 || deadline.isBefore(from.toLocalDate()))
      throw new IllegalArgumentException("Periksa durasi dan tanggal akhir.");
    List<Span> slots = new ArrayList<>();
    long remaining = duration, largest = 0;
    for (LocalDate d = from.toLocalDate();
        !d.isAfter(deadline) && remaining > 0;
        d = d.plusDays(1)) {
      var free = day(p, d.equals(from.toLocalDate()) ? from : d.atStartOfDay()).slots;
      for (Span s : free) largest = Math.max(largest, s.minutes());
      var use = take(free, remaining, split);
      slots.addAll(use);
      remaining -= minutes(use);
    }
    String status =
        remaining > 0
            ? "Insufficient Time"
            : !slots.get(slots.size() - 1).end.toLocalDate().equals(from.toLocalDate())
                ? "Fits Before Deadline"
                : slots.size() > 1 ? "Fits With Split Sessions" : "Fits Today";
    return new Fit(slots, split ? remaining : remaining > 0 ? duration - largest : 0, status);
  }

  public record Week(
      double[] daily,
      double[] types,
      double total,
      double capacity,
      int active,
      List<String> conflicts) {
    public double percent() {
      return 100 * total / capacity;
    }

    public String zone() {
      return SimulationEngine.zone(percent());
    }
  }

  public static String zone(double percent) {
    return percent <= 65 ? "Aman" : percent <= 85 ? "Waspada" : "Overload";
  }

  public static Week week(Profile p, LocalDate monday, boolean peak, LocalDate asOf) {
    double[] daily = new double[7], types = new double[3];
    Set<String> conflicts = new LinkedHashSet<>();
    int active = 0;
    for (Activity a : p.activities) {
      if (!a.active()) continue;
      active++;
      int type = a instanceof FixedSchedule ? 0 : a instanceof DynamicActivity ? 1 : 2;
      double[] loads = distribution(p, a, monday, peak, asOf);
      for (int i = 0; i < 7; i++) {
        double load = loads[i];
        daily[i] += load;
        types[type] += load;
      }
    }
    for (int i = 0; i < 7; i++) conflicts.addAll(conflicts(events(p, monday.plusDays(i))));
    return new Week(
        daily,
        types,
        Arrays.stream(daily).sum(),
        7 * p.capacity.planned,
        active,
        List.copyOf(conflicts));
  }

  private static void adjust(double[] days, LocalDate monday, LocalDate date, double hours) {
    long index = ChronoUnit.DAYS.between(monday, date);
    if (index >= 0 && index < 7) days[(int) index] += hours;
  }

  private static double[] distribution(
      Profile p, Activity a, LocalDate monday, boolean peak, LocalDate asOf) {
    double[] daily = new double[7];
    for (int i = 0; i < 7; i++) daily[i] = a.load(monday.plusDays(i), peak, asOf);
    if (!a.active() || a instanceof FixedSchedule) return daily;
    // Move reserved effort onto its calendar date, keeping only the unscheduled balance at origin.
    Map<LocalDate, Double> used = new HashMap<>();
    for (Session s :
        p.sessions.stream()
            .filter(v -> v.parent.equals(a.id()))
            .sorted(Comparator.comparing(v -> v.span.start))
            .toList()) {
      double demand = a instanceof TargetGoal g ? g.remaining() : a.load(s.occurrence, peak, asOf);
      if (a instanceof TargetGoal && s.span.start.toLocalDate().isBefore(asOf)) continue;
      double prior = used.getOrDefault(s.occurrence, 0.0);
      double allocated = Math.min(s.span.minutes() / 60.0, Math.max(0, demand - prior));
      used.put(s.occurrence, prior + allocated);
      if (a instanceof TargetGoal goal && demand > 0) {
        for (int i = 0; i < 7; i++)
          daily[i] -= goal.load(monday.plusDays(i), peak, asOf) * allocated / demand;
      } else adjust(daily, monday, s.occurrence, -allocated);
      adjust(daily, monday, s.span.start.toLocalDate(), allocated);
    }
    return daily;
  }

  public static double weekly(
      Profile p, Activity a, LocalDate monday, boolean peak, LocalDate asOf) {
    return Arrays.stream(distribution(p, a, monday, peak, asOf)).sum();
  }

  public static List<Activity> recommend(
      Profile p, LocalDate monday, boolean peak, LocalDate asOf) {
    var w = week(p, monday, peak, asOf);
    double total = w.total;
    var optional =
        p.activities.stream()
            .filter(a -> a.active() && !a.protectedTime())
            .sorted(
                Comparator.comparing((Activity a) -> a.details().priority())
                    .reversed()
                    .thenComparing(
                        Comparator.comparingDouble((Activity a) -> weekly(p, a, monday, peak, asOf))
                            .reversed()))
            .toList();
    List<Activity> result = new ArrayList<>();
    for (Activity a : optional) {
      if (total <= w.capacity * 0.85) break;
      double load = weekly(p, a, monday, peak, asOf);
      if (load > 0) {
        result.add(a);
        total -= load;
      }
    }
    return result;
  }

  public record Job(
      Activity activity, LocalDate occurrence, LocalDate release, LocalDate due, long need) {}

  public record Estimate(
      Job job,
      long available,
      long reserved,
      long missing,
      String status,
      List<Session> proposal) {}

  // Earlier deadlines consume working intervals before later tasks can use them.
  public static List<Estimate> plan(
      Profile p,
      LocalDateTime now,
      LocalDate horizon,
      UUID delayed,
      LocalDate until,
      boolean peak) {
    LocalDate today = now.toLocalDate();
    Profile calendar = new Profile();
    calendar.capacity = p.capacity;
    calendar.activities.addAll(p.activities);
    for (Session s : p.sessions) {
      if (s.parent.equals(delayed) && s.span.start.toLocalDate().isBefore(until)) continue;
      calendar.sessions.add(s);
    }
    List<Job> jobs = new ArrayList<>();
    for (Activity a : p.activities) {
      if (!a.active() || a instanceof FixedSchedule) continue;
      if (a instanceof TargetGoal goal) {
        jobs.add(
            new Job(
                a,
                a.details().start(),
                a.details().start(),
                goal.deadline(),
                (long) Math.ceil(goal.remaining() * 60)));
      } else {
        boolean one = a.details().rule().frequency() == Activity.Frequency.OneTime;
        LocalDate start = one ? a.details().start() : today;
        LocalDate end = one ? start : horizon;
        for (LocalDate d = start; !d.isAfter(end); d = d.plusDays(1)) {
          if (!a.occurs(d) || d.isAfter(horizon)) continue;
          LocalDate due =
              a.deadline() == null
                  ? null
                  : d.plusDays(ChronoUnit.DAYS.between(a.details().start(), a.deadline()));
          jobs.add(new Job(a, d, d, due, (long) Math.ceil(a.load(d, peak) * 60 - 1e-9)));
        }
      }
    }
    jobs.sort(
        Comparator.comparing(Job::due, Comparator.nullsLast(Comparator.naturalOrder()))
            .thenComparing(j -> j.activity.details().priority())
            .thenComparing(Job::release));
    List<Estimate> result = new ArrayList<>();
    Map<LocalDate, List<Span>> free = new HashMap<>();
    for (Job j : jobs) {
      LocalDate release = j.release.isBefore(today) ? today : j.release;
      if (j.activity.id().equals(delayed) && until.isAfter(release)) release = until;
      LocalDate due = j.due == null || j.due.isAfter(horizon) ? horizon : j.due;
      long reserved = 0;
      for (Session s : calendar.sessions) {
        if (!s.parent.equals(j.activity.id()) || !s.occurrence.equals(j.occurrence)) continue;
        LocalDateTime from = release.atStartOfDay().isAfter(now) ? release.atStartOfDay() : now;
        if (from.isAfter(due.atTime(23, 59, 59))) continue;
        Span usable = s.span.intersect(new Span(from, due.plusDays(1).atStartOfDay()));
        if (usable == null) continue;
        LocalDate date = usable.start.toLocalDate();
        List<Span> productive = new ArrayList<>();
        for (Window w : calendar.capacity.windows) {
          Span part = usable.intersect(new Span(date.atTime(w.start), date.atTime(w.end)));
          if (part != null) productive.add(part);
        }
        // A later calendar edit can put a fixed event over an existing reservation.
        List<Span> collisions =
            events(calendar, date).stream()
                .filter(event -> event.span != s.span)
                .map(Event::span)
                .toList();
        reserved += minutes(subtract(productive, collisions));
      }
      long remaining = Math.max(0, j.need - reserved), available = reserved;
      List<Session> proposal = new ArrayList<>();
      for (LocalDate d = release; !d.isAfter(due); d = d.plusDays(1)) {
        var open =
            free.computeIfAbsent(
                d, key -> day(calendar, key.equals(today) ? now : key.atStartOfDay()).slots);
        available += minutes(open);
        if (remaining <= 0) continue;
        var used = take(open, remaining, true);
        for (Span s : used) proposal.add(new Session(j.activity.id(), j.occurrence, s));
        remaining -= minutes(used);
        free.put(d, subtract(open, used));
      }
      String status =
          j.need == 0
              ? "Completed"
              : j.due != null && j.due.isBefore(today)
                  ? "Overdue"
                  : remaining > 0 ? "At Risk" : "On Track";
      result.add(new Estimate(j, available, reserved, remaining, status, List.copyOf(proposal)));
    }
    return result;
  }
}
