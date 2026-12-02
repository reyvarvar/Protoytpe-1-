package whatwedo;

import javax.swing.*;
import whatwedo.ui.MainFrame;

public final class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            UIManager.put("Panel.background",new java.awt.Color(0xF4F7FE));
            new MainFrame().setVisible(true);
        });
    }
}
