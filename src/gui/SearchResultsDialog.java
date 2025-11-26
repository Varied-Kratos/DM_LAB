package gui;

import db.EmployeeRecord;

import javax.swing.*;
import javax.swing.table.DefaultTableModel;
import java.awt.*;
import java.awt.event.ActionEvent;
import java.io.File;
import java.util.List;

/**
 * Modal dialog that shows search results in a JTable and allows exporting them to CSV.
 */
public class SearchResultsDialog extends JDialog {
    private final JTable table;

    public SearchResultsDialog(Window owner, List<EmployeeRecord> results) {
        super(owner, "Search Results", ModalityType.APPLICATION_MODAL);
        setLayout(new BorderLayout(8,8));

        DefaultTableModel model = new DefaultTableModel(new String[]{"ID","Name","Surname","Department","Salary","Phone"}, 0) {
            @Override public boolean isCellEditable(int row, int column) { return false; }
        };

        // Sort results by ID before populating table
        java.util.List<EmployeeRecord> sorted = new java.util.ArrayList<>(results);
        sorted.sort(java.util.Comparator.comparingLong(EmployeeRecord::getId));

        table = new JTable(model);
        for (EmployeeRecord r : sorted) {
            model.addRow(new Object[]{r.getId(), r.getName(), r.getSurname(), r.getDepartment(), r.getSalary(), r.getPhoneNumber()});
        }

        JScrollPane scroll = new JScrollPane(table);
        add(scroll, BorderLayout.CENTER);

        JPanel bottom = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton save = new JButton("Save results as CSV");
        JButton close = new JButton("Close");
        bottom.add(save);
        bottom.add(close);
        add(bottom, BorderLayout.SOUTH);

        save.addActionListener((ActionEvent e) -> {
            JFileChooser fc = new JFileChooser();
            fc.setDialogTitle("Save search results as CSV");
            int res = fc.showSaveDialog(this);
            if (res != JFileChooser.APPROVE_OPTION) return;
            File f = fc.getSelectedFile();
            try {
                util.CsvExporter.exportRecords(results, f);
                JOptionPane.showMessageDialog(this, "Exported to: " + f.getAbsolutePath());
            } catch (Exception ex) {
                JOptionPane.showMessageDialog(this, "Export failed: " + ex.getMessage(), "Error", JOptionPane.ERROR_MESSAGE);
            }
        });

        close.addActionListener(e -> dispose());

        setPreferredSize(new Dimension(800, 400));
        pack();
        setLocationRelativeTo(owner);
    }
}
