package whatwedo.ui;

import static whatwedo.ui.Ui.*;

import java.awt.*;
import java.time.*;
import java.util.*;
import javax.swing.*;
import whatwedo.model.*;
import whatwedo.model.Activity.*;

final class ActivityEditor {
  private final JComboBox<String> type =
      new JComboBox<>(new String[] {"Jadwal tetap", "Aktivitas fleksibel", "Target"});
  private final JComboBox<Frequency> frequency = new JComboBox<>(Frequency.values());
  private final JComboBox<Priority> priority = new JComboBox<>(Priority.values());
  private final JCheckBox mandatory = new JCheckBox("Lindungi waktu ini");
  private final JTextField name = new JTextField(22),
      category = new JTextField("Pribadi"),
      notes = new JTextField(),
      start = new JTextField(),
      end = new JTextField(),
      begin = new JTextField("08:00"),
      finish = new JTextField("09:00"),
      hours = new JTextField("1"),
      progress = new JTextField("0"),
      factor = new JTextField("0.2"),
      deadline = new JTextField();
  private final JPanel form = form();
  private final Map<DayOfWeek, JCheckBox> weekdays = new EnumMap<>(DayOfWeek.class);
  private final Activity original;
  private final boolean duplicate;

  private ActivityEditor(Activity a, LocalDate day, boolean goal, boolean duplicate) {
    original = a;
    this.duplicate = duplicate;
    for (DayOfWeek d : DayOfWeek.values())
      weekdays.put(d, new JCheckBox(d.getDisplayName(java.time.format.TextStyle.SHORT, ID)));
    type.setSelectedIndex(goal ? 2 : 0);
    priority.setSelectedItem(Priority.Sedang);
    frequency.setSelectedItem(Frequency.OneTime);
    start.setText(day.toString());
    weekdays.get(day.getDayOfWeek()).setSelected(true);
    if (a != null) {
      Details d = a.details();
      name.setText(a.name() + (duplicate ? " (salinan)" : ""));
      category.setText(d.category());
      notes.setText(d.notes());
      priority.setSelectedItem(d.priority());
      mandatory.setSelected(d.mandatory());
      start.setText(d.start().toString());
      end.setText(d.end() == null ? "" : d.end().toString());
      frequency.setSelectedItem(d.rule().frequency());
      weekdays.forEach((k, v) -> v.setSelected(d.rule().days().contains(k)));
      if (a instanceof FixedSchedule f) {
        type.setSelectedIndex(0);
        begin.setText(f.start().toString());
        finish.setText(f.end().toString());
      }
      if (a instanceof DynamicActivity t) {
        type.setSelectedIndex(1);
        hours.setText("" + t.base());
        factor.setText("" + t.uncertainty());
        progress.setText("" + t.progress());
        deadline.setText(t.deadline() == null ? "" : t.deadline().toString());
      }
      if (a instanceof TargetGoal g) {
        type.setSelectedIndex(2);
        hours.setText("" + g.total());
        progress.setText("" + g.progress());
      }
    }
    type.setEnabled(a == null && !goal);
    type.addActionListener(e -> layout());
    frequency.addActionListener(e -> layout());
    layout();
  }

  private void layout() {
    form.removeAll();
    int t = type.getSelectedIndex();
    field(form, "Jenis", type);
    field(form, "Nama", name);
    field(form, "Kategori", category);
    field(form, "Catatan", notes);
    field(form, "Prioritas", priority);
    field(form, "Waktu wajib", mandatory);
    field(form, "Mulai (YYYY-MM-DD)", start);
    if (t == 2 || frequency.getSelectedItem() != Frequency.OneTime)
      field(form, t == 2 ? "Deadline" : "Akhir (opsional)", end);
    if (t != 2) {
      field(form, "Frekuensi", frequency);
      if (frequency.getSelectedItem() == Frequency.Weekly) {
        JPanel days = new JPanel(new GridLayout(1, 7));
        weekdays.values().forEach(days::add);
        field(form, "Hari", days);
      }
    }
    if (t == 0) {
      field(form, "Jam mulai", begin);
      field(form, "Jam selesai", finish);
    } else {
      field(form, t == 2 ? "Target total (jam)" : "Estimasi dasar (jam)", hours);
      if (t == 2 || frequency.getSelectedItem() == Frequency.OneTime)
        field(form, "Sudah dikerjakan (jam)", progress);
      if (t == 1) {
        field(form, "Faktor (0.1–0.5)", factor);
        field(form, "Deadline pertama (opsional)", deadline);
      }
    }
    form.revalidate();
    form.repaint();
  }

  private Activity build() {
    int t = type.getSelectedIndex();
    var days = EnumSet.noneOf(DayOfWeek.class);
    weekdays.forEach(
        (k, v) -> {
          if (v.isSelected()) days.add(k);
        });
    Frequency f = t == 2 ? Frequency.Daily : (Frequency) frequency.getSelectedItem();
    Details d =
        new Details(
            original == null || duplicate ? UUID.randomUUID() : original.id(),
            name.getText(),
            category.getText(),
            notes.getText(),
            (Priority) priority.getSelectedItem(),
            mandatory.isSelected(),
            LocalDate.parse(start.getText().strip()),
            f == Frequency.OneTime ? null : optional(end),
            new Rule(f, days));
    Activity a =
        switch (t) {
          case 0 ->
              new FixedSchedule(
                  d,
                  LocalTime.parse(begin.getText().strip()),
                  LocalTime.parse(finish.getText().strip()));
          case 1 ->
              new DynamicActivity(
                  d,
                  number(hours),
                  number(factor),
                  f == Frequency.OneTime ? number(progress) : 0,
                  optional(deadline));
          default -> new TargetGoal(d, number(hours), number(progress));
        };
    if (original != null && !duplicate) {
      a.setActive(original.active());
      for (LocalDate date : original.completed()) if (a.occurs(date)) a.setDone(date, true);
    }
    return a;
  }

  static Activity show(
      Component parent, Activity a, LocalDate date, boolean goal, boolean duplicate) {
    return show(parent, a, date, goal, duplicate, false);
  }

  static Activity show(
      Component parent,
      Activity a,
      LocalDate date,
      boolean goal,
      boolean duplicate,
      boolean protect) {
    ActivityEditor e = new ActivityEditor(a, date, goal, duplicate);
    if (protect) {
      e.mandatory.setSelected(true);
      e.priority.setSelectedItem(Priority.Wajib);
    }
    var pane = scroll(e.form);
    pane.setPreferredSize(new Dimension(530, 430));
    while (JOptionPane.showConfirmDialog(
            parent,
            pane,
            "Detail aktivitas",
            JOptionPane.OK_CANCEL_OPTION,
            JOptionPane.PLAIN_MESSAGE)
        == JOptionPane.OK_OPTION) {
      try {
        return e.build();
      } catch (RuntimeException ex) {
        error(parent, ex);
      }
    }
    return null;
  }
}
