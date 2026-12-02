package whatwedo.ui;

import static whatwedo.ui.Ui.*;

import java.awt.*;
import java.time.*;
import java.time.temporal.ChronoUnit;
import java.util.*;
import java.util.List;
import javax.swing.*;
import whatwedo.engine.SimulationEngine;
import whatwedo.engine.SimulationEngine.*;
import whatwedo.engine.SimulationEngine.Event;
import whatwedo.model.*;
import whatwedo.model.Activity.*;

final class TodayPanel extends JPanel {
  private final MainFrame app;
  private LocalDate preview;
  private LocalDateTime rendered;
  private final JLabel clock = label("", 17, true),
      free = label("", 25, true),
      agenda = label("", 25, true),
      count = label("", 25, true);
  private final JLabel next = label("", 14, false);
  private final JTextArea details = report("");
  private final Timeline timeline = new Timeline();
  private final JProgressBar progress = new JProgressBar();

  TodayPanel(MainFrame app) {
    super(new BorderLayout(0, 10));
    this.app = app;
    JPanel head = new JPanel(new GridLayout(0, 1));
    head.add(
        row(
            clock,
            button(
                "Preview Date",
                () -> {
                  String d =
                      JOptionPane.showInputDialog(
                          this, "Tanggal pratinjau (YYYY-MM-DD)", now().toLocalDate());
                  if (d != null)
                    try {
                      preview = LocalDate.parse(d.strip());
                      refresh();
                    } catch (Exception e) {
                      error(this, e);
                    }
                }),
            button(
                "Today",
                () -> {
                  preview = null;
                  refresh();
                })));
    JPanel actions =
        row(
            button("Can I Fit This?", this::fit),
            button("What If I Delay?", this::delay),
            button("Auto Schedule", () -> app.allocate(null)));
    head.add(actions);
    add(head, BorderLayout.NORTH);
    JPanel body = new JPanel(new BorderLayout(0, 10)),
        kpis = new JPanel(new GridLayout(1, 3, 9, 0));
    kpis.add(metric("Waktu bebas", free));
    kpis.add(metric("Agenda tersisa¹", agenda));
    kpis.add(metric("Agenda hari ini", count));
    body.add(kpis, BorderLayout.NORTH);
    JPanel center = new JPanel(new BorderLayout(0, 8));
    JPanel strip = card(new GridLayout(0, 1));
    strip.add(next);
    progress.setStringPainted(true);
    strip.add(progress);
    center.add(strip, BorderLayout.NORTH);
    JSplitPane split = new JSplitPane(JSplitPane.VERTICAL_SPLIT, scroll(timeline), scroll(details));
    split.setResizeWeight(.55);
    split.setBorder(null);
    center.add(split);
    body.add(center);
    add(body);
  }

  private JPanel metric(String title, JLabel value) {
    JPanel p = card(new GridLayout(2, 1));
    p.add(label(title, 13, false));
    p.add(value);
    return p;
  }

  private LocalDateTime now() {
    return preview == null ? LocalDateTime.now() : preview.atStartOfDay();
  }

  void tick() {
    LocalDateTime n = now();
    clock.setText(
        (preview == null ? "" : "Pratinjau · ")
            + date(n.toLocalDate())
            + "   "
            + n.toLocalTime().withNano(0));
    if (rendered == null || !n.truncatedTo(ChronoUnit.MINUTES).equals(rendered)) refresh();
  }

  void refresh() {
    var n = now();
    rendered = n.truncatedTo(ChronoUnit.MINUTES);
    tick();
    var d = SimulationEngine.day(app.profile, n);
    timeline.update(n, d.events());
    free.setText(mins(d.free()));
    agenda.setText(mins(d.occupied()));
    count.setText("" + d.events().size());
    var upcoming = d.events().stream().filter(e -> e.span().start().isAfter(n)).findFirst();
    String when =
        upcoming
            .map(
                e ->
                    e.activity().name()
                        + " dalam "
                        + mins(Duration.between(n, e.span().start()).toMinutes()))
            .orElse("Tidak ada agenda berikutnya");
    String running =
        d.events().stream()
            .filter(e -> !e.span().start().isAfter(n) && e.span().end().isAfter(n))
            .map(e -> e.activity().name())
            .reduce((a, b) -> a + ", " + b)
            .orElse("—");
    next.setText("Berlangsung: " + running + "     •     Berikutnya: " + when);
    int done =
        (int)
            d.events().stream()
                .filter(e -> e.activity().completed().contains(e.occurrence()))
                .count();
    progress.setValue(d.events().isEmpty() ? 0 : 100 * done / d.events().size());
    progress.setString(done + " / " + d.events().size() + " agenda ditandai selesai");
    String greet =
        n.getHour() < 11
            ? "pagi"
            : n.getHour() < 15 ? "siang" : n.getHour() < 18 ? "sore" : "malam";
    var estimates = app.estimates(app.profile, n, null, null, false);
    var outstanding = estimates.stream().filter(e -> e.job().need() > 0).toList();
    String nearest =
        outstanding.stream()
            .filter(e -> e.job().due() != null)
            .findFirst()
            .map(MainFrame::estimate)
            .orElse("Belum ada deadline.");
    StringBuilder text =
        new StringBuilder(
            "Selamat " + greet + ".  " + mins(d.productive()) + " jam produktif tersisa.\n");
    boolean inside =
        app.profile.capacity.windows().stream()
            .anyMatch(
                w -> !n.toLocalTime().isBefore(w.start()) && n.toLocalTime().isBefore(w.end()));
    if (!inside) text.append("Saat ini di luar interval produktif.\n");
    text.append("¹ Agenda dalam interval produktif.\n\nDeadline terdekat\n")
        .append(nearest)
        .append("\n\nKebutuhan belum selesai: ")
        .append(outstanding.size())
        .append(" kejadian dalam periode analisis\n");
    outstanding.stream()
        .filter(e -> !e.job().release().isAfter(n.toLocalDate()) && e.reserved() < e.job().need())
        .forEach(
            e ->
                text.append("• ")
                    .append(e.job().activity().name())
                    .append(" · belum dialokasikan ")
                    .append(mins(e.job().need() - e.reserved()))
                    .append("\n"));
    details.setText(text.toString());
    details.setCaretPosition(0);
  }

  private void fit() {
    JTextField name = new JTextField("Belajar mandiri"),
        hours = new JTextField("1"),
        due = new JTextField(now().toLocalDate().toString());
    JComboBox<Priority> priority = new JComboBox<>(Priority.values());
    priority.setSelectedItem(Priority.Sedang);
    JCheckBox split = new JCheckBox("Boleh dipecah", true);
    JPanel form = form();
    field(form, "Aktivitas", name);
    field(form, "Durasi (jam)", hours);
    field(form, "Prioritas", priority);
    field(form, "Sampai tanggal", due);
    field(form, "Sesi", split);
    while (JOptionPane.showConfirmDialog(
            this, form, "Can I Fit This?", JOptionPane.OK_CANCEL_OPTION)
        == JOptionPane.OK_OPTION) {
      try {
        if (name.getText().isBlank()) throw new IllegalArgumentException("Isi nama aktivitas.");
        long need =
            (long) Math.ceil(Activity.finite(number(hours), 1.0 / 60, 100000, "Durasi") * 60);
        var n = now();
        LocalDate deadline = optional(due);
        if (deadline == null) deadline = n.toLocalDate();
        Fit fit = SimulationEngine.fit(app.profile, n, deadline, need, split.isSelected());
        String msg =
            fit.status()
                + "\n"
                + fit.slots().stream()
                    .map(s -> s.start() + " – " + s.end().toLocalTime())
                    .collect(java.util.stream.Collectors.joining("\n"))
                + (fit.missing() > 0 ? "\nKekurangan " + mins(fit.missing()) : "");
        String[] options =
            fit.missing() > 0
                ? new String[] {"Try Again", "Cancel"}
                : new String[] {"Add to Schedule", "Try Again", "Cancel"};
        var result = scroll(report(msg));
        result.setPreferredSize(new Dimension(430, 190));
        int choice =
            JOptionPane.showOptionDialog(
                this,
                result,
                "Hasil simulasi",
                JOptionPane.DEFAULT_OPTION,
                JOptionPane.PLAIN_MESSAGE,
                null,
                options,
                options[0]);
        if (choice < 0 || options[choice].equals("Cancel")) return;
        if (options[choice].equals("Try Again")) continue;
        for (Span s : fit.slots()) {
          LocalDate day = s.start().toLocalDate();
          var meta =
              new Details(
                  UUID.randomUUID(),
                  name.getText(),
                  "Sesi pribadi",
                  "",
                  (Priority) priority.getSelectedItem(),
                  false,
                  day,
                  null,
                  new Rule(Frequency.OneTime, Set.of()));
          app.profile.activities.add(
              new FixedSchedule(meta, s.start().toLocalTime(), s.end().toLocalTime()));
        }
        app.changed();
        return;
      } catch (RuntimeException e) {
        error(this, e);
      }
    }
  }

  private void delay() {
    var n = now();
    var base = app.estimates(app.profile, n, null, null, false);
    Activity[] tasks =
        base.stream()
            .filter(e -> e.job().need() > 0 && e.job().due() != null)
            .map(e -> e.job().activity())
            .distinct()
            .toArray(Activity[]::new);
    if (tasks.length == 0) {
      message(this, "What If I Delay?", "Tambahkan aktivitas dengan deadline terlebih dahulu.");
      return;
    }
    var task = new JComboBox<>(tasks);
    var until = new JTextField(n.toLocalDate().plusDays(1).toString());
    JPanel f = form();
    field(f, "Aktivitas", task);
    field(f, "Tunda sampai", until);
    if (JOptionPane.showConfirmDialog(this, f, "What If I Delay?", JOptionPane.OK_CANCEL_OPTION)
        != JOptionPane.OK_OPTION) return;
    try {
      var d = LocalDate.parse(until.getText().strip());
      if (d.isBefore(n.toLocalDate()))
        throw new IllegalArgumentException("Pilih hari ini atau setelahnya.");
      var trial = app.estimates(app.profile, n, ((Activity) task.getSelectedItem()).id(), d, false);
      StringBuilder output = new StringBuilder("Estimasi setelah penundaan sampai " + d + "\n");
      for (int i = 0; i < trial.size(); i++)
        if (trial.get(i).job().activity() == task.getSelectedItem()
            || trial.get(i).missing() != base.get(i).missing())
          output
              .append("\n")
              .append(MainFrame.estimate(trial.get(i)))
              .append("\nDefisit skenario awal: ")
              .append(mins(base.get(i).missing()))
              .append("\n");
      message(this, "Perbandingan penundaan", output.toString());
    } catch (RuntimeException e) {
      error(this, e);
    }
  }

  private static final class Timeline extends JPanel {
    List<Event> events = List.of();
    LocalDateTime n;

    void update(LocalDateTime now, List<Event> value) {
      n = now;
      events = value;
      setPreferredSize(new Dimension(420, Math.max(125, 48 + 30 * events.size())));
      revalidate();
      repaint();
    }

    protected void paintComponent(Graphics graphics) {
      super.paintComponent(graphics);
      Graphics2D g = (Graphics2D) graphics.create();
      g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
      int left = 160, width = Math.max(30, getWidth() - left - 24);
      g.setColor(Color.WHITE);
      g.fillRect(0, 0, getWidth(), getHeight());
      if (n != null) {
        for (int h = 0; h <= 24; h += 4) {
          int x = left + width * h / 24;
          g.setColor(LINE);
          g.drawLine(x, 22, x, getHeight());
          g.setColor(MUTED);
          g.drawString("" + h, x - 4, 16);
        }
        int y = 33;
        for (Event e : events) {
          long begin =
              Math.max(
                  0,
                  Duration.between(n.toLocalDate().atStartOfDay(), e.span().start()).toMinutes());
          long end =
              Math.min(
                  1440,
                  Duration.between(n.toLocalDate().atStartOfDay(), e.span().end()).toMinutes());
          boolean clash =
              events.stream().anyMatch(other -> other != e && e.span().overlaps(other.span()));
          g.setColor(
              e.activity().completed().contains(e.occurrence())
                  ? GREEN
                  : clash
                      ? RED
                      : e.activity() instanceof FixedSchedule
                          ? BLUE
                          : e.activity() instanceof TargetGoal ? PURPLE : ORANGE);
          g.fillRoundRect(
              left + (int) (begin * width / 1440),
              y,
              (int) Math.max(3, (end - begin) * width / 1440),
              18,
              8,
              8);
          g.setColor(INK);
          g.clipRect(0, y - 2, left - 4, 23);
          g.drawString((e.activity().protectedTime() ? "◆ " : "") + e.activity().name(), 8, y + 14);
          g.setClip(null);
          y += 30;
        }
        if (events.isEmpty()) {
          g.setColor(MUTED);
          g.drawString("Belum ada agenda.", 12, 58);
        }
        int x = left + n.toLocalTime().toSecondOfDay() * width / 86400;
        g.setColor(INDIGO);
        g.drawLine(x, 22, x, getHeight());
      }
      g.dispose();
    }
  }
}
