package whatwedo.ui;

import static whatwedo.ui.Ui.*;

import java.awt.*;
import java.util.Locale;
import javax.swing.*;
import whatwedo.engine.SimulationEngine.Week;

final class StressMeterPanel extends JPanel {
  private final Week data;

  StressMeterPanel(Week data) {
    this.data = data;
    setPreferredSize(new Dimension(380, 150));
    setBackground(Color.WHITE);
  }

  protected void paintComponent(Graphics graphics) {
    super.paintComponent(graphics);
    Graphics2D g = (Graphics2D) graphics.create();
    g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
    double pct = data.percent();
    int w = getWidth() - 36;
    Color zone = pct <= 65 ? GREEN : pct <= 85 ? ORANGE : RED;
    g.setColor(MUTED);
    g.drawString("WORKLOAD STRESS METER", 18, 21);
    g.setFont(getFont().deriveFont(Font.BOLD, 26));
    g.setColor(INK);
    g.drawString(
        String.format(Locale.forLanguageTag("id-ID"), "%.1f%%   %s", pct, data.zone()), 16, 54);
    g.setColor(LINE);
    g.fillRoundRect(18, 65, w, 12, 12, 12);
    g.setColor(zone);
    g.fillRoundRect(18, 65, (int) (w * Math.min(100, pct) / 100), 12, 12, 12);
    int x = 18;
    Color[] colors = {BLUE, ORANGE, PURPLE};
    for (int i = 0; i < 3; i++) {
      int length = data.total() > 0 ? (int) Math.round(w * data.types()[i] / data.total()) : 0;
      g.setColor(colors[i]);
      g.fillRect(x, 94, length, 8);
      x += length;
    }
    g.setFont(getFont().deriveFont(12f));
    String[] types = {"Tetap", "Fleksibel", "Target"};
    for (int i = 0; i < 3; i++) {
      int pos = 18 + i * w / 3;
      g.setColor(colors[i]);
      g.fillOval(pos, 116, 9, 9);
      g.setColor(INK);
      g.drawString(types[i] + " " + hours(data.types()[i]), pos + 14, 125);
    }
    g.dispose();
  }
}
