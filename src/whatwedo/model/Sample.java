package whatwedo.model;

import static whatwedo.model.Activity.*;

import java.time.*;
import java.util.*;
import whatwedo.engine.SimulationEngine.Profile;

public final class Sample {
  private Sample() {}

  public static Profile semester(LocalDate today) {
    Profile p = new Profile();
    LocalDate monday = today.with(DayOfWeek.MONDAY);
    String[] classes = {
      "Kuliah PBO",
      "Kuliah Basis Data",
      "Kuliah DAA",
      "Praktikum",
      "UKM Robotika",
      "Rapat evaluasi bulanan",
      "Responsi"
    };
    int[] begin = {8, 10, 9, 13, 20, 10, 9}, end = {11, 12, 12, 17, 23, 12, 11};
    for (int i = 0; i < classes.length; i++) {
      LocalDate start = i < 5 ? monday : today;
      Frequency freq = i < 5 ? Frequency.Weekly : i == 5 ? Frequency.Monthly : Frequency.OneTime;
      var days =
          switch (i) {
            case 0, 1 -> Set.of(DayOfWeek.MONDAY, DayOfWeek.THURSDAY);
            case 4 -> Set.of(DayOfWeek.TUESDAY, DayOfWeek.SATURDAY);
            default -> Set.of(DayOfWeek.of(i % 5 + 1));
          };
      Details d =
          new Details(
              UUID.randomUUID(),
              classes[i],
              i == 4 ? "UKM" : "Kampus",
              "",
              i == 4 ? Priority.Sedang : Priority.Wajib,
              i != 4,
              start,
              start.plusWeeks(16),
              new Rule(freq, days));
      p.activities.add(new FixedSchedule(d, LocalTime.of(begin[i], 0), LocalTime.of(end[i], 0)));
    }
    String[] tasks = {
      "BEM",
      "Laporan praktikum",
      "Persiapan presentasi DAA",
      "Pembuatan laporan proyek",
      "Pembuatan PPT",
      "Kepanitiaan",
      "Belajar Machine Learning",
      "Belajar Computer Vision"
    };
    int[] hours = {5, 6, 4, 8, 3, 5, 2, 2};
    for (int i = 0; i < tasks.length; i++) {
      Frequency f =
          i >= 6 ? Frequency.Daily : i == 0 || i == 5 ? Frequency.Weekly : Frequency.OneTime;
      LocalDate start = f == Frequency.OneTime ? today : monday;
      Details d =
          new Details(
              UUID.randomUUID(),
              tasks[i],
              i == 0 || i == 5 ? "Organisasi" : "Belajar",
              "",
              i >= 5 ? Priority.Rendah : Priority.Tinggi,
              false,
              start,
              f == Frequency.OneTime ? null : monday.plusWeeks(16),
              new Rule(f, Set.of(today.getDayOfWeek())));
      p.activities.add(
          new DynamicActivity(
              d, hours[i], 0.2, 0, f == Frequency.OneTime ? today.plusDays(i % 3) : null));
    }
    Details goal =
        new Details(
            UUID.randomUUID(),
            "Menjadi Asprak PBO",
            "Target semester",
            "Persiapan seleksi asisten praktikum",
            Priority.Tinggi,
            false,
            today,
            today.plusWeeks(5),
            new Rule(Frequency.Daily, Set.of()));
    p.activities.add(new TargetGoal(goal, 80, 30));
    return p;
  }
}
