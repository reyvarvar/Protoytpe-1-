package whatwedo.ui;

import static whatwedo.ui.Ui.*;

import java.awt.*;
import java.time.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.table.*;
import whatwedo.engine.SimulationEngine;
import whatwedo.engine.SimulationEngine.*;
import whatwedo.model.*;
import whatwedo.storage.ProfileStorage;

final class SimulatorPanel extends JPanel {
  private final MainFrame app;
  private Profile trial;
  private LocalDate monday = LocalDate.now().with(DayOfWeek.MONDAY);
  private boolean peak;
  private final JPanel content = new JPanel(new BorderLayout(8, 8));
  private final JLabel period = label("", 15, true);

  SimulatorPanel(MainFrame app) {
    super(new BorderLayout(0, 8));
    this.app = app;
    var mode = new JComboBox<>(new String[] {"Minggu normal", "Minggu sibuk"});
    mode.addActionListener(
        e -> {
          peak = mode.getSelectedIndex() == 1;
          refresh();
        });
    JPanel controls = new JPanel(new GridLayout(0, 1));
    controls.add(
        row(
            button(
                "‹",
                () -> {
                  monday = monday.minusWeeks(1);
                  refresh();
                }),
            period,
            button(
                "›",
                () -> {
                  monday = monday.plusWeeks(1);
                  refresh();
                }),
            mode,
            button("Kapasitas", this::capacity),
            button("Tambah hipotetis", () -> edit(null))));
    controls.add(
        row(
            button(
                "Reset Simulation",
                () -> {
                  trial = null;
                  refresh();
                }),
            button("Try Recommendation", this::tryRecommendation),
            button("Compare Scenario", this::compare),
            button(
                "Apply Changes",
                () -> {
                  if (confirm(this, "Terapkan aktivitas dan kapasitas skenario ke profil asli?")) {
                    app.profile = ProfileStorage.copy(trial);
                    app.changed();
                  }
                })));
    add(controls, BorderLayout.NORTH);
    add(content);
  }

  void invalidateScenario() {
    trial = null;
  }

  private LocalDate asOf() {
    LocalDate now = LocalDate.now();
    return now.isAfter(monday.plusDays(6)) ? monday : now;
  }

  private Week week(Profile p, boolean mode) {
    return SimulationEngine.week(p, monday, mode, asOf());
  }

  private List<Activity> rec() {
    return SimulationEngine.recommend(trial, monday, peak, asOf());
  }

  private void edit(Activity orig) {
    Activity a = ActivityEditor.show(this, orig, monday, false, false);
    if (a != null) {
      if (orig != null) trial.remove(orig);
      trial.activities.add(a);
      refresh();
    }
  }

  private void capacity() {
    Capacity c = trial.capacity;
    String v = JOptionPane.showInputDialog(this, "Kapasitas rencana per hari (jam)", c.planned());
    if (v != null)
      try {
        trial.capacity =
            new Capacity(
                c.windows(), c.sleep(), c.personal(), Double.parseDouble(v.replace(',', '.')));
        refresh();
      } catch (RuntimeException e) {
        error(this, e);
      }
  }

  private void tryRecommendation() {
    List<Activity> optional = rec();
    if (optional.isEmpty()) {
      message(
          this,
          "Rekomendasi",
          week(trial, peak).percent() > 85
              ? "Kegiatan wajib sudah melewati ambang. Pertimbangkan menolak tanggung jawab baru."
              : "Beban masih dalam ambang 85%.");
      return;
    }
    optional.forEach(a -> a.setActive(false));
    refresh();
  }

  private static String summary(Week w) {
    return "Beban "
        + hours(w.total())
        + "   /   kapasitas "
        + hours(w.capacity())
        + "   /   sisa "
        + hours(Math.max(0, w.capacity() - w.total()))
        + "   /   defisit "
        + hours(Math.max(0, w.total() - w.capacity()))
        + "\n"
        + w.active()
        + " aktivitas aktif   ·   "
        + w.conflicts().size()
        + " konflik";
  }

  private List<Estimate> risks(Profile p, boolean mode) {
    LocalDateTime from =
        monday.equals(LocalDate.now().with(DayOfWeek.MONDAY))
            ? LocalDateTime.now()
            : monday.atStartOfDay();
    return app.estimates(p, from, null, null, mode).stream()
        .filter(e -> e.job().due() != null && e.missing() > 0)
        .toList();
  }

  private void compare() {
    JPanel pair = new JPanel(new GridLayout(1, 2, 10, 0));
    Week baseline = week(app.profile, false), scenario = week(trial, peak);
    for (boolean original : List.of(true, false)) {
      Profile p = original ? app.profile : trial;
      Week w = original ? baseline : scenario;
      JPanel box = card(new BorderLayout());
      box.add(
          label(original ? "Skenario awal" : "Skenario simulasi", 18, true), BorderLayout.NORTH);
      box.add(new StressMeterPanel(w));
      long free = 0;
      for (int i = 0; i < 7; i++)
        free += SimulationEngine.day(p, monday.plusDays(i).atStartOfDay()).free();
      box.add(
          report(
              summary(w)
                  + "\nWaktu kosong "
                  + mins(free)
                  + "\nDeadline berisiko: "
                  + risks(p, !original && peak).size()),
          BorderLayout.SOUTH);
      pair.add(box);
    }
    StringBuilder changes =
        new StringBuilder("Penghematan: " + hours(baseline.total() - scenario.total()) + "\n");
    for (Activity a : trial.activities) {
      var before = app.profile.activities.stream().filter(b -> b.id().equals(a.id())).findFirst();
      if (before.isEmpty() || !fingerprint(a).equals(fingerprint(before.get())))
        changes.append("• ").append(a.name()).append("\n");
    }
    JPanel body = new JPanel(new BorderLayout());
    body.add(pair);
    body.add(report(changes.toString()), BorderLayout.SOUTH);
    JOptionPane.showMessageDialog(
        this, scroll(body), "Compare Scenario", JOptionPane.PLAIN_MESSAGE);
  }

  private String fingerprint(Activity a) {
    Profile p = new Profile();
    p.activities.add(a);
    return ProfileStorage.encode(p);
  }

  void refresh() {
    if (trial == null) trial = ProfileStorage.copy(app.profile);
    Week w = week(trial, peak);
    period.setText(date(monday));
    content.removeAll();
    JPanel overview = new JPanel(new GridLayout(1, 2, 8, 0));
    overview.add(new StressMeterPanel(w));
    StringBuilder analysis = new StringBuilder(summary(w)).append("\n");
    for (int i = 0; i < 7; i++)
      if (w.daily()[i] > trial.capacity.planned())
        analysis
            .append("\nOverload ")
            .append(date(monday.plusDays(i)))
            .append(": ")
            .append(hours(w.daily()[i]));
    overview.add(scroll(report(analysis.toString())));
    content.add(overview, BorderLayout.NORTH);
    Profile displayed = trial;
    var model =
        new AbstractTableModel() {
          final String[] cols = {"What-If", "Aktivitas", "Prioritas", "Beban minggu"};

          public int getRowCount() {
            return displayed.activities.size();
          }

          public int getColumnCount() {
            return cols.length;
          }

          public String getColumnName(int c) {
            return cols[c];
          }

          public Class<?> getColumnClass(int c) {
            return c == 0 ? Boolean.class : String.class;
          }

          public boolean isCellEditable(int r, int c) {
            return c == 0;
          }

          public Object getValueAt(int r, int c) {
            Activity a = displayed.activities.get(r);
            return switch (c) {
              case 0 -> a.active();
              case 1 -> a.name();
              case 2 -> a.details().priority().toString();
              default -> hours(SimulationEngine.weekly(displayed, a, monday, peak, asOf()));
            };
          }

          public void setValueAt(Object v, int r, int c) {
            displayed.activities.get(r).setActive((boolean) v);
            SwingUtilities.invokeLater(() -> refresh());
          }
        };
    JTable table = new JTable(model);
    table.setRowHeight(30);
    content.add(scroll(table));
    JPanel bottom = new JPanel(new BorderLayout());
    var options = rec();
    double saved =
        options.stream()
            .mapToDouble(a -> SimulationEngine.weekly(trial, a, monday, peak, asOf()))
            .sum();
    String advice =
        w.percent() <= 85
            ? "Beban mingguan dalam ambang rencana."
            : options.isEmpty()
                ? "Beban wajib melampaui 85%."
                : "Coba kurangi "
                    + options
                    + " · proyeksi "
                    + Math.round(w.percent())
                    + "% → "
                    + Math.round(100 * (w.total() - saved) / w.capacity())
                    + "%.";
    bottom.add(
        report(
            advice
                + "\n"
                + "Mode sibuk menambah 30% pada beban fleksibel. Gauge menunjukkan beban"
                + " waktu."));
    bottom.add(
        row(
            button(
                "Edit estimasi terpilih",
                () -> {
                  int r = table.getSelectedRow();
                  if (r >= 0) edit(trial.activities.get(r));
                  else message(this, "Edit estimasi", "Pilih aktivitas terlebih dahulu.");
                })),
        BorderLayout.SOUTH);
    content.add(bottom, BorderLayout.SOUTH);
    content.revalidate();
    content.repaint();
  }

  static void insights(MainFrame app, JPanel panel) {
    panel.removeAll();
    LocalDate now = LocalDate.now(), monday = now.with(DayOfWeek.MONDAY);
    Week normal = SimulationEngine.week(app.profile, monday, false, now),
        peak = SimulationEngine.week(app.profile, monday, true, now);
    JPanel charts = new JPanel(new GridLayout(1, 2, 10, 0));
    charts.add(new StressMeterPanel(normal));
    charts.add(
        new JPanel() {
          protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g = (Graphics2D) graphics.create();
            g.setColor(Color.WHITE);
            g.fillRect(0, 0, getWidth(), getHeight());
            double max =
                Math.max(
                    app.profile.capacity.planned(), Arrays.stream(normal.daily()).max().orElse(0));
            int w = Math.max(10, (getWidth() - 24) / 7), h = Math.max(10, getHeight() - 56);
            for (int i = 0; i < 7; i++) {
              double v = normal.daily()[i];
              int size = (int) (h * v / max), x = 12 + i * w;
              g.setColor(v > app.profile.capacity.planned() ? RED : INDIGO);
              g.fillRoundRect(x, h + 23 - size, w - 8, size, 6, 6);
              g.setColor(INK);
              g.drawString(hours(v), x, h + 18 - size);
              g.drawString(
                  monday
                      .plusDays(i)
                      .getDayOfWeek()
                      .getDisplayName(java.time.format.TextStyle.SHORT, ID),
                  x,
                  h + 43);
            }
            g.dispose();
          }
        });
    panel.add(charts, BorderLayout.NORTH);
    StringBuilder info = new StringBuilder();
    if (app.profile.activities.isEmpty())
      info.append("Belum ada aktivitas. Tambahkan jadwal atau muat semester contoh di Settings.\n");
    int high = 0, low = 0;
    for (int i = 1; i < 7; i++) {
      if (normal.daily()[i] > normal.daily()[high]) high = i;
      if (normal.daily()[i] < normal.daily()[low]) low = i;
    }
    info.append("Minggu ")
        .append(date(monday))
        .append("\nNormal ")
        .append(hours(normal.total()))
        .append("   /   Sibuk ")
        .append(hours(peak.total()))
        .append("\nTerpadat: ")
        .append(date(monday.plusDays(high)))
        .append("   /   Terlonggar: ")
        .append(date(monday.plusDays(low)));
    app.profile.activities.stream()
        .filter(Activity::active)
        .max(
            Comparator.comparingDouble(
                a -> SimulationEngine.weekly(app.profile, a, monday, false, now)))
        .ifPresent(a -> info.append("\nBeban terbesar: ").append(a.name()));
    info.append("\n\nKonflik kalender (").append(normal.conflicts().size()).append(")\n");
    normal.conflicts().forEach(v -> info.append(v).append("\n"));
    info.append("\nDeadline dan kebutuhan tanpa alokasi\n");
    for (Estimate e : app.estimates(app.profile, LocalDateTime.now(), null, null, false))
      if (e.missing() > 0 || e.job().need() > e.reserved())
        info.append(MainFrame.estimate(e)).append("\n\n");
    panel.add(scroll(report(info.toString())));
    panel.revalidate();
    panel.repaint();
  }
}
