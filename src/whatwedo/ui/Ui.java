package whatwedo.ui;

import java.awt.*;
import java.time.*;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import javax.swing.*;
import javax.swing.border.*;

final class Ui {
  static final Color BG = new Color(0xf4f7fe),
      INK = new Color(0x1e293b),
      MUTED = new Color(0x64748b),
      INDIGO = new Color(0x4f46e5),
      LINE = new Color(0xe2e8f0),
      BLUE = new Color(0x3b82f6),
      ORANGE = new Color(0xf97316),
      PURPLE = new Color(0x8b5cf6),
      GREEN = new Color(0x10b981),
      RED = new Color(0xf43f5e);
  static final Locale ID = Locale.forLanguageTag("id-ID");

  private Ui() {}

  static String hours(double n) {
    return String.format(ID, "%.1f j", n);
  }

  static String mins(long n) {
    return (n / 60) + " j " + (n % 60) + " m";
  }

  static String date(LocalDate d) {
    return d.format(DateTimeFormatter.ofPattern("EEE, d MMM yyyy", ID));
  }

  static JLabel label(String s, int size, boolean bold) {
    JLabel l = new JLabel(s);
    l.setForeground(INK);
    l.setFont(new Font("SansSerif", bold ? Font.BOLD : Font.PLAIN, size));
    return l;
  }

  static JButton button(String name, Runnable action) {
    JButton b = new JButton(name);
    b.setFocusPainted(false);
    b.setBackground(Color.WHITE);
    b.setForeground(INK);
    b.setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
    b.addActionListener(e -> action.run());
    return b;
  }

  static JPanel card(LayoutManager layout) {
    JPanel p = new JPanel(layout);
    p.setBackground(Color.WHITE);
    p.setBorder(new CompoundBorder(new LineBorder(LINE, 1, true), new EmptyBorder(12, 14, 12, 14)));
    return p;
  }

  static JPanel row(Component... items) {
    JPanel p = new JPanel(new FlowLayout(FlowLayout.LEFT, 7, 4));
    p.setOpaque(false);
    for (var c : items) p.add(c);
    return p;
  }

  static JScrollPane scroll(Component c) {
    JScrollPane s = new JScrollPane(c);
    s.setBorder(null);
    s.getVerticalScrollBar().setUnitIncrement(16);
    return s;
  }

  static JTextArea report(String value) {
    JTextArea t = new JTextArea(value);
    t.setEditable(false);
    t.setLineWrap(true);
    t.setWrapStyleWord(true);
    t.setMargin(new Insets(12, 14, 12, 14));
    t.setForeground(INK);
    t.setFont(new Font("SansSerif", Font.PLAIN, 14));
    return t;
  }

  static boolean confirm(Component c, String text) {
    return JOptionPane.showConfirmDialog(c, text, "WhatWeDo", JOptionPane.YES_NO_OPTION)
        == JOptionPane.YES_OPTION;
  }

  static void message(Component c, String title, String value) {
    var s = scroll(report(value));
    s.setPreferredSize(new Dimension(510, 230));
    JOptionPane.showMessageDialog(c, s, title, JOptionPane.PLAIN_MESSAGE);
  }

  static void error(Component c, Exception e) {
    JOptionPane.showMessageDialog(
        c,
        e.getMessage() == null ? "Periksa nilai yang dimasukkan." : e.getMessage(),
        "Periksa kembali",
        JOptionPane.ERROR_MESSAGE);
  }

  static JPanel form() {
    return card(new GridBagLayout());
  }

  static void field(JPanel p, String title, JComponent input) {
    GridBagConstraints g = new GridBagConstraints();
    g.gridy = p.getComponentCount() / 2;
    g.gridx = 0;
    g.anchor = GridBagConstraints.WEST;
    g.insets = new Insets(3, 4, 3, 10);
    p.add(label(title, 13, false), g);
    g.gridx = 1;
    g.weightx = 1;
    g.fill = GridBagConstraints.HORIZONTAL;
    p.add(input, g);
  }

  static double number(JTextField t) {
    return Double.parseDouble(t.getText().strip().replace(',', '.'));
  }

  static LocalDate optional(JTextField t) {
    return t.getText().isBlank() ? null : LocalDate.parse(t.getText().strip());
  }
}
