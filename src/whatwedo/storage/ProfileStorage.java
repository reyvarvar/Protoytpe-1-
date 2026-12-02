package whatwedo.storage;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.stream.Collectors;
import whatwedo.engine.SimulationEngine.*;
import whatwedo.model.*;
import whatwedo.model.Activity.*;

public final class ProfileStorage {
  private ProfileStorage() {}

  public static String windows(Capacity c) {
    return c.windows().stream().map(Window::toString).collect(Collectors.joining(","));
  }

  public static Capacity capacity(String intervals, double sleep, double personal, double planned) {
    List<Window> windows = new ArrayList<>();
    for (String pair : intervals.split(",", -1)) {
      String[] parts = pair.strip().split("-", -1);
      if (parts.length != 2)
        throw new IllegalArgumentException("Gunakan interval seperti 07:00-12:00,13:00-18:00.");
      windows.add(new Window(LocalTime.parse(parts[0].strip()), LocalTime.parse(parts[1].strip())));
    }
    return new Capacity(windows, sleep, personal, planned);
  }

  private static String row(Object... fields) {
    List<String> values = new ArrayList<>();
    for (Object field : fields) {
      String value = field == null ? "" : field.toString();
      values.add(Base64.getEncoder().encodeToString(value.getBytes(StandardCharsets.UTF_8)));
    }
    return String.join("\t", values) + "\n";
  }

  public static String encode(Profile p) {
    var text = new StringBuilder("WhatWeDo/1\n");
    Capacity c = p.capacity;
    text.append(row("capacity", windows(c), c.sleep(), c.personal(), c.planned()));
    for (Activity a : p.activities) {
      Details d = a.details();
      text.append(
          row(
              "activity",
              d.id(),
              d.name(),
              d.category(),
              d.notes(),
              d.priority(),
              d.mandatory(),
              d.start(),
              d.end(),
              d.rule().frequency(),
              join(d.rule().days()),
              a.active(),
              join(a.completed())));
      if (a instanceof FixedSchedule f) text.append(row("fixed", f.start(), f.end()));
      else if (a instanceof DynamicActivity t)
        text.append(row("dynamic", t.base(), t.uncertainty(), t.progress(), t.deadline()));
      else if (a instanceof TargetGoal g) text.append(row("goal", g.total(), g.progress()));
    }
    for (Session s : p.sessions)
      text.append(row("session", s.parent(), s.occurrence(), s.span().start(), s.span().end()));
    return text.append("END\n").toString();
  }

  private static String join(Collection<?> values) {
    return values.stream().map(Object::toString).sorted().collect(Collectors.joining(","));
  }

  private static String[] fields(String line) {
    String[] parts = line.split("\t", -1);
    for (int i = 0; i < parts.length; i++)
      parts[i] = new String(Base64.getDecoder().decode(parts[i]), StandardCharsets.UTF_8);
    return parts;
  }

  private static void check(boolean valid) {
    if (!valid) throw new IllegalArgumentException("Struktur profil tidak valid.");
  }

  private static boolean bool(String s) {
    check(s.equals("true") || s.equals("false"));
    return Boolean.parseBoolean(s);
  }

  private static LocalDate date(String s) {
    return s.isEmpty() ? null : LocalDate.parse(s);
  }

  private static double n(String s) {
    return Double.parseDouble(s);
  }

  public static Profile decode(String text) {
    List<String> lines = text.lines().toList();
    check(
        lines.size() >= 3
            && lines.get(0).equals("WhatWeDo/1")
            && lines.get(lines.size() - 1).equals("END"));
    Profile p = new Profile();
    String[] c = fields(lines.get(1));
    check(c.length == 5 && c[0].equals("capacity"));
    p.capacity = capacity(c[1], n(c[2]), n(c[3]), n(c[4]));
    Set<UUID> ids = new HashSet<>();
    for (int i = 2; i < lines.size() - 1; i++) {
      String[] v = fields(lines.get(i));
      if (v[0].equals("session")) {
        check(v.length == 5);
        Session s =
            new Session(
                UUID.fromString(v[1]),
                LocalDate.parse(v[2]),
                new Span(LocalDateTime.parse(v[3]), LocalDateTime.parse(v[4])));
        Activity parent = p.find(s.parent());
        check(
            !(parent instanceof FixedSchedule)
                && parent.occurs(s.occurrence())
                && !s.span().start().toLocalDate().isBefore(s.occurrence())
                && s.span().start().toLocalDate().equals(s.span().end().toLocalDate())
                && (!(parent instanceof TargetGoal)
                    || parent.details().start().equals(s.occurrence()))
                && !p.sessions.contains(s));
        p.sessions.add(s);
        continue;
      }
      check(v.length == 13 && v[0].equals("activity"));
      var days = EnumSet.noneOf(DayOfWeek.class);
      if (!v[10].isEmpty()) for (String day : v[10].split(",")) days.add(DayOfWeek.valueOf(day));
      Details d =
          new Details(
              UUID.fromString(v[1]),
              v[2],
              v[3],
              v[4],
              Priority.valueOf(v[5]),
              bool(v[6]),
              LocalDate.parse(v[7]),
              date(v[8]),
              new Rule(Frequency.valueOf(v[9]), days));
      check(ids.add(d.id()));
      String[] t = fields(lines.get(++i));
      Activity a =
          switch (t[0]) {
            case "fixed" -> {
              check(t.length == 3);
              yield new FixedSchedule(d, LocalTime.parse(t[1]), LocalTime.parse(t[2]));
            }
            case "dynamic" -> {
              check(t.length == 5);
              yield new DynamicActivity(d, n(t[1]), n(t[2]), n(t[3]), date(t[4]));
            }
            case "goal" -> {
              check(t.length == 3);
              yield new TargetGoal(d, n(t[1]), n(t[2]));
            }
            default -> throw new IllegalArgumentException("Tipe aktivitas tidak dikenal.");
          };
      a.setActive(bool(v[11]));
      if (!v[12].isEmpty())
        for (String done : v[12].split(",")) a.setDone(LocalDate.parse(done), true);
      p.activities.add(a);
    }
    return p;
  }

  public static Profile copy(Profile p) {
    return decode(encode(p));
  }

  public static Profile load(Path path) throws IOException {
    try {
      return decode(Files.readString(path));
    } catch (RuntimeException ex) {
      throw new IOException("Isi profil rusak atau versinya tidak didukung.", ex);
    }
  }

  public static void save(Path path, String snapshot) throws IOException {
    Path dir = path.toAbsolutePath().getParent();
    Files.createDirectories(dir);
    Path temp = Files.createTempFile(dir, "whatwedo-", ".tmp");
    try {
      Files.writeString(temp, snapshot);
      try {
        Files.move(temp, path, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
      } catch (AtomicMoveNotSupportedException e) {
        Files.move(temp, path, StandardCopyOption.REPLACE_EXISTING);
      }
    } finally {
      Files.deleteIfExists(temp);
    }
  }
}
