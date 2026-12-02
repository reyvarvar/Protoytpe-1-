import static whatwedo.engine.SimulationEngine.*;

import java.io.IOException;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import whatwedo.engine.SimulationEngine.*;
import whatwedo.model.*;
import whatwedo.model.Activity.*;
import whatwedo.storage.ProfileStorage;

public final class SimulationTest {
  private static final LocalDate MON = LocalDate.of(2025, 1, 6);
  private static int checks;

  private static void test(String name, boolean ok) {
    assert ok : name;
    checks++;
  }

  private static boolean near(double actual, double expected) {
    return Math.abs(actual - expected) < 0.00001;
  }

  private static Details details(
      String name, LocalDate start, LocalDate end, Frequency f, Priority priority) {
    return new Details(
        UUID.randomUUID(),
        name,
        "Kuliah",
        "catatan\nβ,\t✓",
        priority,
        false,
        start,
        end,
        new Rule(f, Set.of(DayOfWeek.MONDAY, DayOfWeek.WEDNESDAY)));
  }

  private static FixedSchedule fixed(String name, Frequency f, int begin, int end) {
    return new FixedSchedule(
        details(name, MON, null, f, Priority.Wajib), LocalTime.of(begin, 0), LocalTime.of(end, 0));
  }

  private static DynamicActivity task(String name, double hours, LocalDate due) {
    return new DynamicActivity(
        details(name, MON, null, Frequency.OneTime, Priority.Rendah), hours, .25, 0, due);
  }

  private static Profile profile(Activity... activities) {
    Profile p = new Profile();
    p.activities.addAll(List.of(activities));
    return p;
  }

  private static boolean rejects(Runnable run) {
    try {
      run.run();
      return false;
    } catch (IllegalArgumentException ex) {
      return true;
    }
  }

  private static Week report(Profile p) {
    return week(p, MON, false, MON);
  }

  private static void models() {
    var c = Capacity.defaults();
    test("Kapasitas default", near(c.planned() * 7, 98));
    test("Kapasitas pribadi", near(new Capacity(c.windows(), 8, 3, 8).planned() * 7, 56));
    test("Tolak kapasitas nol", rejects(() -> new Capacity(c.windows(), 7, 3, 0)));
    test("Tolak kapasitas negatif", rejects(() -> new Capacity(c.windows(), 7, 3, -1)));
    var f = fixed("PBO", Frequency.Weekly, 9, 11);
    test("Beban jadwal tetap", near(report(profile(f)).total(), 4));
    var t = task("Laporan", 4, MON.plusDays(1));
    test("Estimasi normal", near(t.load(MON, false), 5));
    test("Estimasi sibuk", near(t.load(MON, true), 6.5));
    var goal =
        new TargetGoal(
            details("Asprak", MON, MON.plusDays(3), Frequency.Daily, Priority.Tinggi), 10, 2);
    test("Target kurang dari tujuh hari", near(report(profile(goal)).total(), 8));
    test("Target selesai", new TargetGoal(goal.details(), 10, 10).remaining() == 0);
    test(
        "Target overdue",
        plan(profile(goal), MON.plusWeeks(1).atStartOfDay(), MON.plusWeeks(2), null, null, false)
            .get(0)
            .status()
            .equals("Overdue"));
    test("Daily", fixed("Baca", Frequency.Daily, 7, 8).occurs(MON.plusDays(18)));
    test("Weekly", f.occurs(MON.plusDays(2)) && !f.occurs(MON.plusDays(1)));
    LocalDate jan = LocalDate.of(2025, 1, 31);
    var monthly =
        new FixedSchedule(
            details("Evaluasi", jan, null, Frequency.Monthly, Priority.Sedang),
            LocalTime.NOON,
            LocalTime.of(13, 0));
    test("Monthly", monthly.occurs(jan.plusMonths(2)));
    test("Tanggal bulanan hilang", !monthly.occurs(LocalDate.of(2025, 2, 28)));
    test("One-Time", t.occurs(MON) && !t.occurs(MON.plusDays(1)));
    f.setDone(MON, true);
    test(
        "Selesai per tanggal",
        f.completed().contains(MON) && !f.completed().contains(MON.plusWeeks(1)));
  }

  private static void intervals() {
    var night = fixed("Malam", Frequency.OneTime, 22, 2);
    test(
        "Lintas tengah malam",
        events(profile(night), MON.plusDays(1)).size() == 1
            && near(night.load(MON.plusDays(1), false), 2));
    var f = fixed("Kuliah", Frequency.OneTime, 9, 12);
    test(
        "Bentrok penuh",
        conflicts(events(profile(f, fixed("Rapat", Frequency.OneTime, 9, 12)), MON)).size() == 1);
    var p = profile(f, fixed("Rapat", Frequency.OneTime, 11, 14));
    test("Bentrok sebagian", report(p).conflicts().size() == 1);
    test(
        "Interval bersarang",
        report(profile(f, fixed("Kelas", Frequency.OneTime, 10, 11))).conflicts().size() == 1);
    test(
        "Berdampingan",
        report(profile(f, fixed("Jeda", Frequency.OneTime, 12, 13))).conflicts().isEmpty());
    test("Overlap dihitung sekali", day(p, MON.atStartOfDay()).occupied() == 240);
    test("Waktu bebas hari ini", day(p, MON.atTime(14, 0)).free() == 480);
    test("Agenda berlangsung", day(p, MON.atTime(11, 30)).occupied() == 90);
    test("Sesudah hari produktif", day(p, MON.atTime(23, 30)).free() == 0);
    f.setActive(false);
    test("Nonaktif", near(report(p).total(), 3) && report(p).conflicts().isEmpty());
    var fit = fit(p, MON.atTime(14, 0), MON, 120, false);
    test("Slot tanpa bentrok", fit.slots().get(0).start().equals(MON.atTime(14, 0)));
    test(
        "Split",
        fit(p, MON.atTime(14, 0), MON, 420, true).status().equals("Fits With Split Sessions"));
    test("Slot tunggal kurang", fit(p, MON.atTime(14, 0), MON, 420, false).missing() == 180);
    test(
        "Lintas tanggal",
        fit(p, MON.atTime(22, 30), MON.plusDays(1), 120, false)
            .status()
            .equals("Fits Before Deadline"));
  }

  private static void workloads() {
    var p = profile(task("Deadline", 16, MON));
    Week w = report(p);
    test("Overload harian", w.daily()[0] > 14 && w.percent() < 65);
    test("Batas 65", zone(65).equals("Aman") && zone(65.01).equals("Waspada"));
    test("Batas 85", zone(85).equals("Waspada") && zone(85.01).equals("Overload"));
    var mandatory = fixed("Wajib", Frequency.Daily, 7, 22);
    p.activities.add(mandatory);
    test("Beban di atas 100", report(p).percent() > 100);
    var rec = recommend(p, MON, false, MON);
    test("Lindungi wajib", !rec.contains(mandatory));
    test("Rekomendasi greedy", rec.equals(List.of(p.activities.get(0))));
    Profile trial = ProfileStorage.copy(p);
    trial.activities.get(0).setActive(false);
    test(
        "What-If independen",
        p.activities.get(0).active() && report(p).total() > report(trial).total());
    var a = task("Pertama", 8, MON);
    var b = task("Kedua", 8, MON);
    var estimates = plan(profile(a, b), MON.atStartOfDay(), MON, null, null, false);
    test(
        "Deadline kumulatif", estimates.get(0).missing() == 0 && estimates.get(1).missing() == 360);
    test(
        "Tunda besok",
        plan(profile(a), MON.atStartOfDay(), MON, a.id(), MON.plusDays(1), false).get(0).missing()
            == 600);
    var fixed = fixed("Kelas", Frequency.OneTime, 8, 11);
    Profile schedule = profile(a, fixed);
    var sessions = plan(schedule, MON.atStartOfDay(), MON, null, null, false).get(0).proposal();
    test(
        "Auto Schedule hormati kelas",
        !sessions.isEmpty()
            && sessions.stream()
                .noneMatch(s -> s.span().overlaps(events(schedule, MON).get(0).span())));
    schedule.sessions.addAll(sessions);
    test(
        "Auto Schedule idempoten",
        plan(schedule, MON.atStartOfDay(), MON, null, null, false).get(0).proposal().isEmpty());
    var goal =
        new TargetGoal(
            details("Asprak", MON, MON.plusDays(6), Frequency.Daily, Priority.Tinggi), 20, 10);
    var goals = profile(goal);
    double load = report(goals).total();
    goals.sessions.addAll(
        plan(goals, MON.atStartOfDay(), goal.deadline(), null, null, false).get(0).proposal());
    test(
        "Sesi target dihitung sekali",
        !goals.sessions.isEmpty() && near(report(goals).total(), load));
    test("Alokasi tidak menambah progres", goal.progress() == 10);
    Profile clash = profile(task("Persiapan", 4, MON));
    Activity reservation = clash.activities.get(0);
    clash.sessions.add(
        new Session(reservation.id(), MON, new Span(MON.atTime(7, 0), MON.atTime(12, 0))));
    clash.activities.add(fixed("Ujian baru", Frequency.OneTime, 7, 12));
    Estimate revised = plan(clash, MON.atStartOfDay(), MON, null, null, false).get(0);
    test(
        "Konflik sesi tidak menjadi kredit deadline",
        revised.reserved() == 0 && !revised.proposal().isEmpty());
    var later = profile(task("Tugas", 4, MON.plusDays(2)));
    Activity parent = later.activities.get(0);
    later.sessions.add(
        new Session(
            parent.id(),
            MON,
            new Span(MON.plusDays(1).atTime(8, 0), MON.plusDays(1).atTime(11, 0))));
    test(
        "Distribusi sesi antarhari",
        near(report(later).daily()[0], 2) && near(report(later).daily()[1], 3));
    test(
        "Jam berjalan tidak ditawarkan",
        day(later, MON.atTime(7, 0, 15)).slots().get(0).start().equals(MON.atTime(7, 1)));
  }

  private static void persistence() throws IOException {
    DynamicActivity a = task("Riset, β & robot\nPBO", 3, MON.plusDays(2));
    var p = profile(a);
    p.sessions.addAll(
        plan(p, MON.atStartOfDay(), MON.plusDays(2), null, null, false).get(0).proposal());
    a.setDone(MON, true);
    Path file = Files.createTempFile("whatwedo-test-", ".wwd");
    try {
      ProfileStorage.save(file, ProfileStorage.encode(p));
      Profile q = ProfileStorage.load(file);
      test(
          "Save dan Load",
          q.activities.get(0).completed().contains(MON) && q.sessions.equals(p.sessions));
      test(
          "Karakter khusus",
          q.activities.get(0).name().equals(a.name())
              && q.activities.get(0).details().notes().equals(a.details().notes()));
      Files.writeString(file, "WhatWeDo/1\nrusak");
      boolean failed = false;
      try {
        ProfileStorage.load(file);
      } catch (IOException ex) {
        failed = true;
      }
      test("File rusak", failed);
      var empty = profile();
      test(
          "Profil kosong",
          ProfileStorage.copy(empty).activities.isEmpty() && report(empty).total() == 0);
    } finally {
      Files.deleteIfExists(file);
    }
  }

  public static void main(String[] args) throws Exception {
    if (!SimulationTest.class.desiredAssertionStatus())
      throw new IllegalStateException("Jalankan dengan -ea.");
    models();
    intervals();
    workloads();
    persistence();
    System.out.println(checks + " pemeriksaan lulus.");
  }
}
