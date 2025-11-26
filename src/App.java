import db.DatabaseManager;
import gui.MainFrame;

import javax.swing.*;
import java.io.File;
import java.io.IOException;


public class App {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {}

            int choice = JOptionPane.showOptionDialog(null,
                    "Choose action:",
                    "Start",
                    JOptionPane.DEFAULT_OPTION,
                    JOptionPane.QUESTION_MESSAGE,
                    null,
                    new String[]{"Create New DB", "Open Existing DB", "Cancel"},
                    "Create New DB");

            if (choice == 2 || choice == JOptionPane.CLOSED_OPTION) {
                System.exit(0);
            }

            JFileChooser fc = new JFileChooser();
            DatabaseManager mgr = new DatabaseManager();
            File base = null;
            try {
                if (choice == 0) {
                    // Create new DB: save dialog to choose base name
                    fc.setDialogTitle("Choose database file (will create .data and .index)");
                    int res = fc.showSaveDialog(null);
                    if (res != JFileChooser.APPROVE_OPTION) System.exit(0);
                    File f = fc.getSelectedFile();
                    base = deriveBase(f);
                    mgr.createNew(base.getAbsolutePath());
                } else if (choice == 1) {
                    // Open existing DB
                    fc.setDialogTitle("Select existing .data or base file (.data/.index)");
                    int res = fc.showOpenDialog(null);
                    if (res != JFileChooser.APPROVE_OPTION) System.exit(0);
                    File f = fc.getSelectedFile();
                    base = deriveBase(f);
                    mgr.open(base.getAbsolutePath());
                }

                MainFrame mf = new MainFrame(mgr, base);
                mf.setVisible(true);
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(null, "Failed to open/create DB: " + ex.getMessage());
                System.exit(1);
            }
        });
    }

    private static File deriveBase(File f) {
        String name = f.getAbsolutePath();
        if (name.endsWith(".data")) name = name.substring(0, name.length() - 5);
        else if (name.endsWith(".index")) name = name.substring(0, name.length() - 6);
        return new File(name);
    }
}
