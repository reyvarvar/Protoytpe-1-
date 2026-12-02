package whatwedo.ui;

import static whatwedo.ui.Ui.*;

import java.awt.*;
import java.awt.event.*;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.List;
import javax.swing.*;
import javax.swing.border.EmptyBorder;
import whatwedo.engine.SimulationEngine;
import whatwedo.engine.SimulationEngine.*;
import whatwedo.model.*;
import whatwedo.storage.ProfileStorage;

public final class MainFrame extends JFrame {
  Profile profile = new Profile();
  final Path file = Path.of("data", "profil.wwd");
  private final CardLayout cards = new CardLayout();
  private final JPanel pages = new JPanel(cards), navigation = new JPanel();
  private final JLabel status = label("Profil lokal", 12, false), title = label("Today", 30, true);
  private final Map<String, JButton> links = new LinkedHashMap<>();
  private final String[] names = {
    "Today", "Schedule", "Simulator", "Goals", "Insights", "Settings"
  };
  private String current = "Today";
  private boolean dirty, busy, auto = true;
  final TodayPanel today;
  final SchedulePanel schedule, goals;
  final SimulatorPanel simulator;
  final JPanel insights = new JPanel(new BorderLayout()), settings = new JPanel(new BorderLayout());

  public MainFrame() {
    super("WhatWeDo — Personal Workload & Feasibility Simulator");
    setDefaultCloseOperation(DO_NOTHING_ON_CLOSE);
    JPanel sidebar = new JPanel(new BorderLayout());
    sidebar.setBackground(Color.WHITE);
    sidebar.setBorder(new EmptyBorder(24, 14, 18, 14));
    sidebar.setPreferredSize(new Dimension(175, 500));
    JLabel brand = label("WhatWeDo", 24, true);
    brand.setForeground(INDIGO);
    sidebar.add(brand, BorderLayout.NORTH);
    navigation.setLayout(new GridLayout(0, 1, 0, 8));
    navigation.setOpaque(false);
    for (String name : names) {
      JButton link = button(name, () -> open(name));
      link.setHorizontalAlignment(SwingConstants.LEFT);
      link.setBorder(new EmptyBorder(10, 15, 10, 10));
      navigation.add(link);
      links.put(name, link);
    }
    JPanel navWrap = new JPanel(new BorderLayout());
    navWrap.setOpaque(false);
    navWrap.setBorder(new EmptyBorder(32, 0, 0, 0));
    navWrap.add(navigation, BorderLayout.NORTH);
    sidebar.add(navWrap);
    sidebar.add(label("Ruang kerja pribadi", 12, false), BorderLayout.SOUTH);
    add(sidebar, BorderLayout.WEST);
    JPanel body = new JPanel(new BorderLayout(0, 14));
    body.setBorder(new EmptyBorder(20, 20, 10, 20));
    body.add(title, BorderLayout.NORTH);
    body.add(pages);
    body.add(status, BorderLayout.SOUTH);
    add(body);
    today = new TodayPanel(this);
    schedule = new SchedulePanel(this, false);
    goals = new SchedulePanel(this, true);
    simulator = new SimulatorPanel(this);
    Component[] views = {today, schedule, simulator, goals, insights, settings};
    for (int i = 0; i < views.length; i++) pages.add(views[i], names[i]);
    bind("control S", "Simpan", () -> save(file, true));
    bind("control N", "Tambah", () -> edit(null, LocalDate.now(), current.equals("Goals"), false));
    addWindowListener(
        new WindowAdapter() {
          public void windowClosing(WindowEvent e) {
            if (busy) {
              status.setText("Operasi file berlangsung. Tunggu sebelum menutup.");
              return;
            }
            if (dirty) {
              if (auto || confirm(MainFrame.this, "Simpan perubahan sebelum menutup?")) {
                write(file, true, true);
                return;
              }
            }
            dispose();
          }
        });
    Dimension screen = Toolkit.getDefaultToolkit().getScreenSize();
    setSize(Math.min(1280, screen.width - 30), Math.min(800, screen.height - 60));
    setLocationRelativeTo(null);
    open("Today");
    javax.swing.Timer timer =
        new javax.swing.Timer(
            1000,
            e -> {
              if (current.equals("Today")) today.tick();
            });
    timer.start();
    javax.swing.Timer autosave =
        new javax.swing.Timer(
            1600,
            e -> {
              if (dirty && auto && !busy) save(file, false);
            });
    autosave.start();
    addWindowListener(
        new WindowAdapter() {
          public void windowClosed(WindowEvent e) {
            timer.stop();
            autosave.stop();
          }
        });
    if (Files.exists(file)) SwingUtilities.invokeLater(() -> read(file, false));
  }

  private void bind(String key, String name, Runnable run) {
    getRootPane()
        .getInputMap(JComponent.WHEN_IN_FOCUSED_WINDOW)
        .put(KeyStroke.getKeyStroke(key), name);
    getRootPane()
        .getActionMap()
        .put(
            name,
            new AbstractAction() {
              public void actionPerformed(ActionEvent e) {
                run.run();
              }
            });
  }

  void open(String name) {
    current = name;
    title.setText(name);
    cards.show(pages, name);
    links.forEach(
        (n, b) -> {
          b.setBackground(n.equals(name) ? INDIGO : Color.WHITE);
          b.setForeground(n.equals(name) ? Color.WHITE : INK);
        });
    switch (name) {
      case "Today" -> today.refresh();
      case "Schedule" -> schedule.refresh();
      case "Goals" -> goals.refresh();
      case "Simulator" -> simulator.refresh();
      case "Insights" -> SimulatorPanel.insights(this, insights);
      case "Settings" -> settings();
    }
  }

  void changed() {
    dirty = true;
    status.setText("Perubahan menunggu penyimpanan");
    simulator.invalidateScenario();
    open(current);
  }

  void edit(Activity a, LocalDate date, boolean goal, boolean duplicate) {
    Activity value = ActivityEditor.show(this, a, date, goal, duplicate);
    if (value == null) return;
    if (a != null && !duplicate) {
      boolean has = profile.sessions.stream().anyMatch(s -> s.parent().equals(a.id()));
      if (has && !confirm(this, "Hitung ulang alokasi setelah mengedit? Sesi lama akan dilepas."))
        return;
      profile.remove(a);
    }
    profile.activities.add(value);
    changed();
    if (a == null
        && value instanceof DynamicActivity
        && confirm(this, "Cari slot pengerjaan untuk aktivitas ini sekarang?")) allocate(value);
  }

  List<Estimate> estimates(
      Profile p, LocalDateTime from, UUID delayed, LocalDate until, boolean peak) {
    LocalDate horizon = from.toLocalDate().plusDays(6);
    for (Activity a : p.activities)
      if (a.active() && a.deadline() != null && a.deadline().isAfter(horizon))
        horizon = a.deadline();
    return SimulationEngine.plan(p, from, horizon, delayed, until, peak);
  }

  static String estimate(Estimate e) {
    Job j = e.job();
    return j.activity().name()
        + " · "
        + (j.due() == null ? "Tanpa deadline" : j.due())
        + " · "
        + e.status()
        + "\nButuh "
        + mins(j.need())
        + "  /  tersedia "
        + mins(e.available())
        + "  /  defisit "
        + mins(e.missing());
  }

  void allocate(Activity only) {
    List<Session> proposed = new ArrayList<>();
    StringBuilder text = new StringBuilder();
    for (Estimate e : estimates(profile, LocalDateTime.now(), null, null, false)) {
      if (only != null && !only.id().equals(e.job().activity().id())) continue;
      if (e.job().need() == 0) continue;
      text.append(estimate(e)).append("\n");
      for (Session s : e.proposal()) {
        proposed.add(s);
        text.append("    ")
            .append(s.span().start())
            .append(" – ")
            .append(s.span().end().toLocalTime())
            .append("\n");
      }
      text.append("\n");
    }
    if (text.length() == 0) text.append("Semua kebutuhan sudah selesai.");
    JScrollPane preview = scroll(report(text.toString()));
    preview.setPreferredSize(new Dimension(550, 330));
    if (proposed.isEmpty())
      JOptionPane.showMessageDialog(this, preview, "Alokasi waktu", JOptionPane.PLAIN_MESSAGE);
    else if (JOptionPane.showConfirmDialog(
            this, preview, "Terapkan sesi yang diusulkan?", JOptionPane.OK_CANCEL_OPTION)
        == JOptionPane.OK_OPTION) {
      profile.sessions.addAll(proposed);
      changed();
    }
  }

  private void settings() {
    settings.removeAll();
    JPanel f = form();
    Capacity c = profile.capacity;
    JTextField intervals = new JTextField(ProfileStorage.windows(c), 30),
        sleep = new JTextField("" + c.sleep()),
        personal = new JTextField("" + c.personal()),
        target = new JTextField("" + c.planned());
    field(f, "Interval produktif", intervals);
    field(f, "Tidur per hari (jam)", sleep);
    field(f, "Kebutuhan pribadi (jam)", personal);
    field(f, "Kapasitas rencana per hari", target);
    field(
        f,
        "Maksimum teoretis",
        label(hours(7 * (24 - c.sleep() - c.personal())) + " / minggu", 14, true));
    field(
        f,
        "",
        button(
            "Terapkan kapasitas",
            () -> {
              try {
                profile.capacity =
                    ProfileStorage.capacity(
                        intervals.getText(), number(sleep), number(personal), number(target));
                changed();
              } catch (RuntimeException ex) {
                error(this, ex);
              }
            }));
    field(
        f,
        "Waktu terlindungi",
        button(
            "Tambah jadwal wajib",
            () -> {
              Activity a = ActivityEditor.show(this, null, LocalDate.now(), false, false, true);
              if (a != null) {
                profile.activities.add(a);
                changed();
              }
            }));
    field(
        f,
        "Profil lokal",
        row(
            button("Save", () -> save(file, true)),
            button("Load", () -> read(file, true)),
            button("Export", () -> choose(true)),
            button("Import", () -> choose(false))));
    field(
        f,
        "Data contoh",
        button(
            "Load Sample Semester",
            () -> {
              if (profile.activities.isEmpty()
                  || confirm(this, "Ganti profil aktif dengan semester contoh?")) {
                profile = Sample.semester(LocalDate.now());
                changed();
              }
            }));
    JCheckBox autosave = new JCheckBox("Simpan otomatis", auto);
    autosave.addActionListener(e -> auto = autosave.isSelected());
    field(f, "Penyimpanan", autosave);
    JPanel top = new JPanel(new BorderLayout());
    top.add(f, BorderLayout.NORTH);
    top.add(
        report(
            "Kapasitas awal 98 jam/minggu adalah asumsi simulasi. Masukkan jeda makan dan istirahat"
                + " sebagai celah antarinterval. Tandai jadwal wajib sebagai waktu terlindungi."),
        BorderLayout.CENTER);
    settings.add(scroll(top));
    settings.revalidate();
    settings.repaint();
  }

  private void choose(boolean export) {
    JFileChooser fc = new JFileChooser();
    if ((export ? fc.showSaveDialog(this) : fc.showOpenDialog(this)) != JFileChooser.APPROVE_OPTION)
      return;
    Path path = fc.getSelectedFile().toPath();
    if (export) {
      if (!Files.exists(path) || confirm(this, "Timpa file yang dipilih?")) save(path, true);
    } else read(path, true);
  }

  void save(Path path, boolean manual) {
    write(path, manual, false);
  }

  private void write(Path path, boolean manual, boolean close) {
    if (busy) {
      if (manual) status.setText("Tunggu operasi file selesai.");
      return;
    }
    boolean local = path.toAbsolutePath().normalize().equals(file.toAbsolutePath().normalize());
    String snapshot = ProfileStorage.encode(profile);
    busy = true;
    if (local) dirty = false;
    new SwingWorker<Void, Void>() {
      protected Void doInBackground() throws Exception {
        ProfileStorage.save(path, snapshot);
        return null;
      }

      protected void done() {
        busy = false;
        try {
          get();
          status.setText("Tersimpan · " + path);
          if (close && !dirty) dispose();
        } catch (Exception e) {
          if (local) {
            dirty = true;
            auto = false;
          }
          error(MainFrame.this, e);
        }
      }
    }.execute();
  }

  private void read(Path path, boolean ask) {
    if (busy) {
      status.setText("Tunggu operasi file selesai.");
      return;
    }
    if (ask && !confirm(this, "Ganti profil aktif dengan isi file?")) return;
    busy = true;
    setEnabled(false);
    new SwingWorker<Profile, Void>() {
      protected Profile doInBackground() throws Exception {
        return ProfileStorage.load(path);
      }

      protected void done() {
        setEnabled(true);
        busy = false;
        try {
          profile = get();
          changed();
          dirty = !path.equals(file);
          status.setText("Profil dimuat · " + path);
        } catch (Exception e) {
          if (path.equals(file)) auto = false;
          error(MainFrame.this, e);
        }
      }
    }.execute();
  }
}
