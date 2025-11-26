package gui;

import db.DatabaseManager;
import db.FileDatabase;
import db.EmployeeRecord;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.File;
import java.io.IOException;
import java.util.List;
import db.EmployeeRecord;

/**
 * Main application window. Shows a JTable with current DB contents (temporary load)
 * and buttons for operations. All file paths are chosen with JFileChooser dialogs.
 */
public class MainFrame extends JFrame {
    private final DatabaseManager manager;
    private final JTable table;
    private DefaultTableModel tableModel;
    // no hardcoded paths; base path managed by DatabaseManager

    public MainFrame(DatabaseManager manager, File baseFile) {
        super("File DB Manager");
        this.manager = manager;

        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(900, 600);
        setLocationRelativeTo(null);

        tableModel = new DefaultTableModel(new String[]{"ID", "Name", "Surname", "Department", "Salary", "Phone"}, 0) {
            @Override
            public boolean isCellEditable(int row, int column) { return false; }
        };
        table = new JTable(tableModel);

        JScrollPane scroll = new JScrollPane(table);

        // Use a vertical toolbar-like panel for buttons to improve ergonomics
        JPanel buttons = new JPanel();
        buttons.setLayout(new BoxLayout(buttons, BoxLayout.X_AXIS));
        JPanel left = new JPanel();
        left.setLayout(new FlowLayout(FlowLayout.LEFT));
        JButton btnRefresh = new JButton("Refresh");
        JButton btnAdd = new JButton("Add");
        JButton btnEdit = new JButton("Edit");
        JButton btnDeleteKey = new JButton("Delete by Key");
        JButton btnDeleteNonKey = new JButton("Delete by Field");
        JButton btnSearchKey = new JButton("Search by Key");
        JButton btnSearchNonKey = new JButton("Search by Field");
        JButton btnExport = new JButton("Export CSV");
        JButton btnImport = new JButton("Import CSV");
        JButton btnBackup = new JButton("Backup");
        JButton btnRestore = new JButton("Restore");
        JButton btnClear = new JButton("Clear Table");

        left.add(btnRefresh);
        left.add(btnAdd);
        left.add(btnEdit);
        left.add(btnDeleteKey);
        left.add(btnDeleteNonKey);
        left.add(btnSearchKey);
        left.add(btnSearchNonKey);
        left.add(btnExport);
        left.add(btnImport);
        left.add(btnBackup);
        left.add(btnRestore);
        left.add(btnClear);
        buttons.add(left);

        getContentPane().setLayout(new BorderLayout(8,8));
        getContentPane().add(buttons, BorderLayout.NORTH);
        getContentPane().add(scroll, BorderLayout.CENTER);

        // wire actions
        btnRefresh.addActionListener(this::onRefresh);
        btnAdd.addActionListener(this::onAdd);
        btnEdit.addActionListener(this::onEdit);
        btnDeleteKey.addActionListener(this::onDeleteByKey);
        btnDeleteNonKey.addActionListener(this::onDeleteByField);
        btnSearchKey.addActionListener(this::onSearchByKey);
        btnSearchNonKey.addActionListener(this::onSearchByField);
        btnExport.addActionListener(this::onExport);
        btnImport.addActionListener(this::onImport);
        btnBackup.addActionListener(this::onBackup);
        btnRestore.addActionListener(this::onRestore);
        btnClear.addActionListener(this::onClearTable);

        refreshTable();
    }

    private void onRefresh(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        refreshTable();
    }

    private void refreshTable() {
        SwingUtilities.invokeLater(() -> {
            tableModel.setRowCount(0);
            try {
                List<FileDatabase.RecordWithOffset> all = manager.getAllRecords();
                for (FileDatabase.RecordWithOffset rw : all) {
                    EmployeeRecord r = rw.record;
                    tableModel.addRow(new Object[]{r.getId(), r.getName(), r.getSurname(), r.getDepartment(), r.getSalary(), r.getPhoneNumber()});
                }
            } catch (IOException ex) {
                JOptionPane.showMessageDialog(this, "Error reading records: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        });
    }
    
    private void onAdd(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        EmployeeRecord r = showRecordDialog(null);
        if (r == null) return;
        try {
            // check composite uniqueness before attempting to add
            if (manager.isDuplicateComposite(r.getName(), r.getSurname(), r.getPhoneNumber())) {
                JOptionPane.showMessageDialog(this, "An employee with the same name, surname and phone already exists.", "Duplicate", JOptionPane.WARNING_MESSAGE);
                return;
            }
            boolean ok = manager.addEmployee(r);
            if (!ok) JOptionPane.showMessageDialog(this, "Failed to insert record.", "Error", JOptionPane.ERROR_MESSAGE);
            refreshTable();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed to add record: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    private void onEdit(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        int row = table.getSelectedRow();
        if (row < 0) { JOptionPane.showMessageDialog(this, "Select a row to edit."); return; }
        int id = ((Number) tableModel.getValueAt(row, 0)).intValue();
        try {
            EmployeeRecord orig = manager.getByKey(id);
            if (orig == null) { JOptionPane.showMessageDialog(this, "Record not found."); return; }
            EmployeeRecord updated = showRecordDialog(orig);
            if (updated == null) return;
            // Show a confirmation that summarizes the change
            String summary = "Old: " + orig + "\nNew: " + updated + "\n\nProceed with update?";
            int conf = JOptionPane.showConfirmDialog(this, new JScrollPane(new JTextArea(summary)), "Confirm Update", JOptionPane.YES_NO_OPTION);
            if (conf != JOptionPane.YES_OPTION) return;
            boolean ok = manager.updateRecord(id, updated);
            if (!ok) JOptionPane.showMessageDialog(this, "Update failed (primary key conflict?).", "Error", JOptionPane.ERROR_MESSAGE);
            else JOptionPane.showMessageDialog(this, "Record updated.");
            refreshTable();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Error: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }


    private void onDeleteByKey(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String s = JOptionPane.showInputDialog(this, "Enter primary key (int) to delete:");
        if (s == null) return;
        try {
            int key = Integer.parseInt(s.trim());
            EmployeeRecord found = manager.getByKey(key);
            if (found == null) {
                JOptionPane.showMessageDialog(this, "Key not found.");
                return;
            }
            int c = JOptionPane.showConfirmDialog(this, "Delete record?\n" + found.toString(), "Confirm Delete", JOptionPane.YES_NO_OPTION);
            if (c != JOptionPane.YES_OPTION) return;
            boolean ok = manager.deleteByKey(key);
            JOptionPane.showMessageDialog(this, ok ? "Deleted." : "Delete failed.");
            refreshTable();
        } catch (NumberFormatException ex) {
            JOptionPane.showMessageDialog(this, "Invalid integer.");
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Error: " + ex.getMessage());
        }
    }

    private void onDeleteByField(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        JPanel p = new JPanel(new GridLayout(2,2));
        p.add(new JLabel("Field (name/surname/department/salary/phone):"));
        JTextField field = new JTextField();
        p.add(field);
        p.add(new JLabel("Value:"));
        JTextField val = new JTextField();
        p.add(val);
        int res = JOptionPane.showConfirmDialog(this, p, "Delete by Field", JOptionPane.OK_CANCEL_OPTION);
        if (res != JOptionPane.OK_OPTION) return;
        try {
            List<FileDatabase.RecordWithOffset> found = manager.searchByNonKey(field.getText().trim(), val.getText().trim());
            if (found.isEmpty()) { JOptionPane.showMessageDialog(this, "No matches."); return; }
            StringBuilder sb = new StringBuilder();
            for (FileDatabase.RecordWithOffset rw : found) sb.append(rw.record).append("\n");
            int conf = JOptionPane.showConfirmDialog(this, new JScrollPane(new JTextArea("Delete the following records?\n"+sb.toString())), "Confirm Delete", JOptionPane.YES_NO_OPTION);
            if (conf != JOptionPane.YES_OPTION) return;
            int deleted = manager.deleteByNonKey(field.getText().trim(), val.getText().trim());
            JOptionPane.showMessageDialog(this, "Deleted records: " + deleted);
            refreshTable();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Error: " + ex.getMessage());
        }
    }

    private void onSearchByKey(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        String s = JOptionPane.showInputDialog(this, "Enter primary key (int) to search:");
        if (s == null) return;
        try {
            int key = Integer.parseInt(s.trim());
            EmployeeRecord r = manager.getByKey(key);
            if (r == null) JOptionPane.showMessageDialog(this, "Not found.");
            else {
                java.util.List<EmployeeRecord> rows = java.util.Collections.singletonList(r);
                SearchResultsDialog dlg = new SearchResultsDialog(this, rows);
                dlg.setVisible(true);
            }
        } catch (NumberFormatException ex) { JOptionPane.showMessageDialog(this, "Invalid integer."); }
        catch (IOException ex) { JOptionPane.showMessageDialog(this, "Error: " + ex.getMessage()); }
    }

    private void onSearchByField(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        JPanel p = new JPanel(new GridLayout(2,2));
        p.add(new JLabel("Field (name/surname/department/salary/phone):"));
        JTextField field = new JTextField();
        p.add(field);
        p.add(new JLabel("Value:"));
        JTextField val = new JTextField();
        p.add(val);
        int res = JOptionPane.showConfirmDialog(this, p, "Search by Field", JOptionPane.OK_CANCEL_OPTION);
        if (res != JOptionPane.OK_OPTION) return;
        try {
            List<FileDatabase.RecordWithOffset> found = manager.searchByNonKey(field.getText().trim(), val.getText().trim());
            if (found.isEmpty()) {
                JOptionPane.showMessageDialog(this, "No matches.");
            } else {
                java.util.List<EmployeeRecord> rows = new java.util.ArrayList<>();
                for (FileDatabase.RecordWithOffset rw : found) rows.add(rw.record);
                SearchResultsDialog dlg = new SearchResultsDialog(this, rows);
                dlg.setVisible(true);
            }
        } catch (IOException ex) { JOptionPane.showMessageDialog(this, "Error: " + ex.getMessage()); }
    }

    private void onExport(ActionEvent e) {
        if (!manager.isOpen()) {
            JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
            return;
        }
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Export CSV to...");
        int res = fc.showSaveDialog(this);
        if (res != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        if (f.exists()) {
            int c = JOptionPane.showConfirmDialog(this, "File exists. Overwrite?", "Confirm", JOptionPane.YES_NO_OPTION);
            if (c != JOptionPane.YES_OPTION) return;
        }
        try { manager.exportToCsv(f); JOptionPane.showMessageDialog(this, "Exported to: " + f.getAbsolutePath()); }
        catch (IOException ex) { JOptionPane.showMessageDialog(this, "Export failed: " + ex.getMessage()); }
    }

    private void onImport(ActionEvent e) {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Import CSV from...");
        int res = fc.showOpenDialog(this);
        if (res != JFileChooser.APPROVE_OPTION) return;
        File f = fc.getSelectedFile();
        try {
            // Check if database is open
            if (!manager.isOpen()) {
                JOptionPane.showMessageDialog(this, "Database not open. Create or open a database first.", "Error", JOptionPane.ERROR_MESSAGE);
                return;
            }
            int n = manager.importFromCsv(f);
            JOptionPane.showMessageDialog(this, "Inserted: " + n + " records from " + f.getAbsolutePath());
            refreshTable();
        } catch (IOException ex) { JOptionPane.showMessageDialog(this, "Import failed: " + ex.getMessage()); }
    }

    private void onBackup(ActionEvent e) {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Save unified .backup file to...");
        int res = fc.showSaveDialog(this);
        if (res != JFileChooser.APPROVE_OPTION) return;
        File backupFile = fc.getSelectedFile();
        if (backupFile.exists()) {
            int c = JOptionPane.showConfirmDialog(this, "File exists. Overwrite?", "Confirm", JOptionPane.YES_NO_OPTION);
            if (c != JOptionPane.YES_OPTION) return;
        }
        try { manager.createBackup(backupFile); JOptionPane.showMessageDialog(this, "Backup created: " + backupFile.getAbsolutePath()); }
        catch (IOException ex) { JOptionPane.showMessageDialog(this, "Backup failed: " + ex.getMessage()); }
    }

    private void onRestore(ActionEvent e) {
        JFileChooser fc = new JFileChooser();
        fc.setDialogTitle("Select unified .backup file to restore from...");
        int res = fc.showOpenDialog(this);
        if (res != JFileChooser.APPROVE_OPTION) return;
        File backupFile = fc.getSelectedFile();
        int c = JOptionPane.showConfirmDialog(this, "This will overwrite the current database files. Continue?", "Confirm Restore", JOptionPane.YES_NO_OPTION);
        if (c != JOptionPane.YES_OPTION) return;
        try { manager.restoreFromBackup(backupFile); JOptionPane.showMessageDialog(this, "Restore done from: " + backupFile.getAbsolutePath()); refreshTable(); }
        catch (IOException ex) { JOptionPane.showMessageDialog(this, "Restore failed: " + ex.getMessage()); }
    }

    private void onClearTable(ActionEvent e) {
        int c = JOptionPane.showConfirmDialog(this, "Are you sure you want to delete ALL records? This cannot be undone.", "Confirm Clear Table", JOptionPane.YES_NO_OPTION);
        if (c != JOptionPane.YES_OPTION) return;
        try {
            manager.clearDatabase();
            JOptionPane.showMessageDialog(this, "Database cleared.");
            refreshTable();
        } catch (IOException ex) {
            JOptionPane.showMessageDialog(this, "Failed to clear database: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
        }
    }

    // show add/edit dialog. If `existing` is null -> add, else edit
    private EmployeeRecord showRecordDialog(EmployeeRecord existing) {
        JTextField namef = new JTextField();
        JTextField surnamef = new JTextField();
        JComboBox<String> deptc = new JComboBox<>(new String[]{"IT", "Loans", "Security", "HR", "Operations"});
        JTextField salaryf = new JTextField();
        JTextField phonef = new JTextField();
        JTextField idf = new JTextField();
        idf.setEditable(false);
        if (existing != null) {
            idf.setText(String.valueOf(existing.getId()));
            namef.setText(existing.getName());
            surnamef.setText(existing.getSurname());
            deptc.setSelectedItem(existing.getDepartment());
            salaryf.setText(String.valueOf(existing.getSalary()));
            phonef.setText(existing.getPhoneNumber());
        }
        JPanel p = new JPanel(new GridLayout(6,2));
        if (existing != null) { p.add(new JLabel("ID (readonly):")); p.add(idf); }
        p.add(new JLabel("Name:")); p.add(namef);
        p.add(new JLabel("Surname:")); p.add(surnamef);
        p.add(new JLabel("Department:")); p.add(deptc);
        p.add(new JLabel("Salary (double):")); p.add(salaryf);
        p.add(new JLabel("Phone number:")); p.add(phonef);

        int res = JOptionPane.showConfirmDialog(this, p, existing == null ? "Add Employee" : "Edit Employee", JOptionPane.OK_CANCEL_OPTION);
        if (res != JOptionPane.OK_OPTION) return null;
        try {
            String name = namef.getText().trim();
            String surname = surnamef.getText().trim();
            String dept = (String) deptc.getSelectedItem();
            String salText = salaryf.getText().trim();
            String phone = phonef.getText().trim();
            if (name.isEmpty() || surname.isEmpty() || phone.isEmpty()) {
                JOptionPane.showMessageDialog(this, "Name, surname and phone are required.", "Validation", JOptionPane.WARNING_MESSAGE);
                return null;
            }
            double sal;
            try {
                sal = Double.parseDouble(salText);
            } catch (NumberFormatException ex) {
                JOptionPane.showMessageDialog(this, "Invalid numeric value for salary.", "Validation", JOptionPane.WARNING_MESSAGE);
                return null;
            }
            if (existing == null) {
                return new EmployeeRecord(0, name, surname, dept, sal, phone);
            } else {
                EmployeeRecord out = new EmployeeRecord(existing.getId(), name, surname, dept, sal, phone);
                return out;
            }
        } catch (Exception ex) {
            JOptionPane.showMessageDialog(this, "Failed to read input: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            return null;
        }
    }
}
