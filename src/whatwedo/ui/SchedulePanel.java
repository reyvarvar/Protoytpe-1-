package whatwedo.ui;

import static whatwedo.ui.Ui.*;

import java.awt.*;
import java.awt.event.*;
import java.time.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.event.*;
import javax.swing.table.*;
import whatwedo.engine.SimulationEngine;
import whatwedo.engine.SimulationEngine.*;
import whatwedo.engine.SimulationEngine.Event;
import whatwedo.model.*;

final class SchedulePanel extends JPanel {
  private record Entry(Activity activity, LocalDate occurrence) {}

  private final MainFrame app;
  private final boolean goals;
  private final JTextField search = new JTextField(14);
  private final JComboBox<String>
      mode = new JComboBox<>(new String[] {"Daily", "Weekly", "Monthly", "Semua aktivitas"}),
      filter = new JComboBox<>(new String[] {"Semua jenis", "Tetap", "Fleksibel", "Target"});
  private final List<Entry> entries = new ArrayList<>();
  private final JLabel period = label("", 14, true), info = label("", 13, false);
  private final DefaultTableModel model =
      new DefaultTableModel() {
        public boolean isCellEditable(int r, int c) {
          return false;
        }
      };
  private final JTable table = new JTable(model);
  private LocalDate date = LocalDate.now();

  SchedulePanel(MainFrame app, boolean goals) {
    super(new BorderLayout(0, 8));
    this.app = app;
    this.goals = goals;
    JPanel controls = new JPanel(new GridLayout(0, 1));
    if (!goals)
      controls.add(
          row(
              button("‹", () -> move(-1)),
              button(
                  "Today",
                  () -> {
                    date = LocalDate.now();
                    refresh();
                  }),
              button("›", () -> move(1)),
              period,
              mode,
              filter));
    controls.add(
        row(
            label("Cari", 13, true),
            search,
            button(goals ? "Add Goal" : "Add Activity", () -> app.edit(null, date, goals, false)),
            button("Edit", () -> selected(e -> app.edit(e.activity, date, goals, false))),
            button("Duplikat", () -> selected(e -> app.edit(e.activity, date, goals, true))),
            button(
                "Hapus",
                () ->
                    selected(
                        e -> {
                          if (confirm(this, "Hapus " + e.activity.name() + " dan sesi terkait?")) {
                            app.profile.remove(e.activity);
                            app.changed();
                          }
                        }))));
    controls.add(
        row(
            button(
                "Aktif / nonaktif",
                () ->
                    selected(
                        e -> {
                          e.activity.setActive(!e.activity.active());
                          app.changed();
                        })),
            button(
                goals ? "Update Progress" : "Tandai selesai",
                () ->
                    selected(
                        e -> {
                          if (e.activity instanceof TargetGoal)
                            app.edit(e.activity, date, true, false);
                          else if (!e.activity.occurs(e.occurrence)) {
                            info.setText("Tidak ada kejadian dalam rentang tanggal aktivitas ini.");
                          } else if (confirm(
                              this,
                              "Ubah status seluruh kejadian "
                                  + e.activity.name()
                                  + " tanggal "
                                  + e.occurrence
                                  + "?")) {
                            e.activity.setDone(
                                e.occurrence, !e.activity.completed().contains(e.occurrence));
                            app.changed();
                          }
                        })),
            button(
                goals ? "Allocate Time" : "Auto Schedule",
                () -> {
                  if (goals) selected(e -> app.allocate(e.activity));
                  else app.allocate(null);
                })));
    add(controls, BorderLayout.NORTH);
    table.setRowHeight(36);
    table.setFillsViewportHeight(true);
    table.setGridColor(LINE);
    table.setSelectionMode(ListSelectionModel.SINGLE_SELECTION);
    table.setAutoCreateRowSorter(true);
    table.addMouseListener(
        new MouseAdapter() {
          public void mouseClicked(MouseEvent e) {
            if (e.getClickCount() == 2)
              selected(item -> app.edit(item.activity, date, goals, false));
          }
        });
    table
        .getSelectionModel()
        .addListSelectionListener(
            e -> {
              int i = table.getSelectedRow();
              if (i >= 0 && table.convertRowIndexToModel(i) < entries.size()) {
                Activity a = entries.get(table.convertRowIndexToModel(i)).activity;
                info.setText(
                    a.details().category()
                        + "   ·   "
                        + a.details().priority()
                        + "   ·   "
                        + a.details().notes());
              }
            });
    add(scroll(table));
    add(info, BorderLayout.SOUTH);
    search
        .getDocument()
        .addDocumentListener(
            new DocumentListener() {
              public void insertUpdate(DocumentEvent e) {
                refresh();
              }

              public void removeUpdate(DocumentEvent e) {
                refresh();
              }

              public void changedUpdate(DocumentEvent e) {
                refresh();
              }
            });
    filter.addActionListener(e -> refresh());
    mode.addActionListener(e -> refresh());
  }

  private void selected(java.util.function.Consumer<Entry> action) {
    int i = table.getSelectedRow();
    if (i < 0) {
      info.setText("Pilih satu aktivitas terlebih dahulu.");
      return;
    }
    action.accept(entries.get(table.convertRowIndexToModel(i)));
  }

  private void move(int n) {
    date =
        switch (mode.getSelectedIndex()) {
          case 1 -> date.plusWeeks(n);
          case 2 -> date.plusMonths(n);
          default -> date.plusDays(n);
        };
    refresh();
  }

  private void addRow(Activity a, LocalDate d, Object... values) {
    entries.add(new Entry(a, d));
    model.addRow(values);
  }

  void refresh() {
    entries.clear();
    model.setRowCount(0);
    model.setColumnIdentifiers(
        goals
            ? new String[] {
              "Target", "Total", "Progres", "Sisa", "Deadline", "Jam/minggu", "Kelayakan"
            }
            : new String[] {
              "Tanggal", "Aktivitas", "Jenis", "Waktu / estimasi", "Frekuensi", "Status"
            });
    List<Estimate> estimates =
        goals ? app.estimates(app.profile, LocalDateTime.now(), null, null, false) : List.of();
    int m = mode.getSelectedIndex();
    LocalDate from = m == 1 ? date.with(DayOfWeek.MONDAY) : m == 2 ? date.withDayOfMonth(1) : date;
    int count = m == 1 ? 7 : m == 2 ? date.lengthOfMonth() : 1;
    period.setText(date(from));
    String query = search.getText().strip().toLowerCase(ID);
    for (int i = 0; i < (goals ? 1 : count); i++) {
      LocalDate d = from.plusDays(i);
      var events = SimulationEngine.events(app.profile, d);
      for (Activity a : app.profile.activities) {
        if (!(a.name() + " " + a.details().category()).toLowerCase(ID).contains(query)) continue;
        if (goals) {
          if (a instanceof TargetGoal g) {
            String status =
                estimates.stream()
                    .filter(e -> e.job().activity() == a)
                    .map(Estimate::status)
                    .findFirst()
                    .orElse("Nonaktif");
            addRow(
                a,
                d,
                a.name(),
                hours(g.total()),
                Math.round(100 * g.progress() / g.total()) + "%",
                hours(g.remaining()),
                g.deadline()
                    + " ("
                    + java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), g.deadline())
                    + " hari)",
                hours(g.calculateWeeklyLoad(false)),
                status);
          }
          continue;
        }
        int kind = a instanceof FixedSchedule ? 1 : a instanceof DynamicActivity ? 2 : 3;
        if (filter.getSelectedIndex() != 0 && kind != filter.getSelectedIndex()) continue;
        boolean rendered = false;
        if (m != 3)
          for (Event ev : events)
            if (ev.activity() == a) {
              boolean clash =
                  events.stream()
                      .anyMatch(other -> other != ev && ev.span().overlaps(other.span()));
              addRow(
                  a,
                  ev.occurrence(),
                  d,
                  a.name(),
                  filter.getItemAt(kind),
                  ev.span().start().toLocalTime() + " – " + ev.span().end().toLocalTime(),
                  a.details().rule().frequency(),
                  clash ? "Bentrok" : state(a, ev.occurrence()));
              rendered = true;
            }
        if (rendered || (m != 3 && !a.occurs(d))) continue;
        LocalDate occurrence = m == 3 ? a.details().start() : d;
        while (!a.occurs(occurrence)
            && occurrence.isBefore(a.details().start().plusDays(7))
            && m == 3) occurrence = occurrence.plusDays(1);
        String time =
            a instanceof FixedSchedule f
                ? f.start() + " – " + f.end()
                : hours(a.load(occurrence, false));
        addRow(
            a,
            occurrence,
            occurrence,
            a.name(),
            filter.getItemAt(kind),
            time,
            a.details().rule().frequency(),
            state(a, occurrence));
      }
    }
    info.setText(
        entries.isEmpty()
            ? "Belum ada aktivitas yang cocok. Tambahkan aktivitas atau ubah filter."
            : entries.size() + " entri · Klik untuk detail, klik dua kali untuk edit.");
    if (goals)
      table
          .getColumnModel()
          .getColumn(2)
          .setCellRenderer(
              (t, v, s, f, r, c) -> {
                JProgressBar bar = new JProgressBar(0, 100);
                bar.setValue(Integer.parseInt(v.toString().replace("%", "")));
                bar.setStringPainted(true);
                bar.setForeground(PURPLE);
                return bar;
              });
  }

  private String state(Activity a, LocalDate d) {
    return !a.active()
        ? "Nonaktif"
        : a.completed().contains(d) ? "Selesai" : a.protectedTime() ? "Wajib" : "Aktif";
  }
}
