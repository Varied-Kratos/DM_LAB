package util;

import db.EmployeeRecord;

import java.io.BufferedWriter;
import java.io.File;
import java.io.FileWriter;
import java.io.IOException;
import java.util.List;

/**
 * Helper to export a list of EmployeeRecord to CSV.
 */
public class CsvExporter {
    public static void exportRecords(List<EmployeeRecord> records, File targetFile) throws IOException {
        try (BufferedWriter w = new BufferedWriter(new FileWriter(targetFile))) {
            w.write("id,name,surname,department,salary,phoneNumber\n");
            for (EmployeeRecord r : records) {
                StringBuilder sb = new StringBuilder();
                sb.append(r.getId()).append(',');
                sb.append(escape(r.getName())).append(',');
                sb.append(escape(r.getSurname())).append(',');
                sb.append(escape(r.getDepartment())).append(',');
                // salary must be written as raw number without locale formatting
                sb.append(Double.toString(r.getSalary())).append(',');
                sb.append(escape(r.getPhoneNumber()));
                sb.append('\n');
                w.write(sb.toString());
            }
        }
    }

    private static String escape(String s) {
        if (s == null) return "";
        boolean needQuotes = s.contains(",") || s.contains("\n") || s.contains("\"");
        String out = s.replace("\"", "\"\"");
        if (needQuotes) return "\"" + out + "\"";
        return out;
    }
}
