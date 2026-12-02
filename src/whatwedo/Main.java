package whatwedo;

import javax.swing.*;
import whatwedo.ui.MainFrame;

public final class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            for (UIManager.LookAndFeelInfo theme : UIManager.getInstalledLookAndFeels()) {
                if (theme.getName().equals("Nimbus")) {
                    try { UIManager.setLookAndFeel(theme.getClassName()); }
                    catch (ReflectiveOperationException | UnsupportedLookAndFeelException ex) {
                        System.err.println("Tema sistem digunakan: " + ex.getMessage());
                    }
                    break;
                }
            }
            UIManager.put("nimbusSelectionBackground",new java.awt.Color(0x4F46E5));
            UIManager.put("control",new java.awt.Color(0xF4F7FE));
            UIManager.put("Panel.background",new java.awt.Color(0xF4F7FE));
            new MainFrame().setVisible(true);
        });
    }
}
