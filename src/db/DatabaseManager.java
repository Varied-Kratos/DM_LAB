package db;

import btree.BTree;
import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.RandomAccessFile;
import db.SecondaryIndex;
import db.HashUtil;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * High-level manager coordinating the data file (`FileDatabase`) and index file (`BTree`).
 * Provides methods required by the project: create/open DB, add/delete/update/search records,
 * backup/restore, CSV import/export.
 */
public class DatabaseManager {
    private File dataFile;
    private File indexFile;
    private FileDatabase fileDb;
    private BTree btree;
    private File indexesDir; // directory containing all index files
    // secondary indexes
    private SecondaryIndex surnameIndex;
    private SecondaryIndex departmentIndex;
    private SecondaryIndex salaryIndex;
    private SecondaryIndex phoneIndex;
    private SecondaryIndex compositeIndex;

    /**
     * Create a new database with base path (without extension). Data will be stored in `<base>.data` and index in `<base>.index`.
     */
    public void createNew(String basePath) throws IOException {
        closeIfOpen();
        // Create indexes directory to hold all index/list files
        indexesDir = new File(basePath + ".indexes");
        if (!indexesDir.exists()) {
            if (!indexesDir.mkdirs()) {
                throw new IOException("Failed to create indexes directory: " + indexesDir.getAbsolutePath());
            }
        }
        
        dataFile = new File(basePath + ".data");
        indexFile = new File(basePath + ".index");
        fileDb = new FileDatabase(dataFile);
        fileDb.createNew();
        btree = new BTree(indexFile, true);
        // create secondary indexes
        surnameIndex = new SecondaryIndex(new File(indexesDir, "surname.index"), new File(indexesDir, "surname.list"), true);
        departmentIndex = new SecondaryIndex(new File(indexesDir, "department.index"), new File(indexesDir, "department.list"), true);
        salaryIndex = new SecondaryIndex(new File(indexesDir, "salary.index"), new File(indexesDir, "salary.list"), true);
        phoneIndex = new SecondaryIndex(new File(indexesDir, "phone.index"), new File(indexesDir, "phone.list"), true);
        compositeIndex = new SecondaryIndex(new File(indexesDir, "composite.index"), new File(indexesDir, "composite.list"), true);
    }

    /**
     * Search for records with salary > threshold. Uses salary secondary index if available.
     */
    public List<FileDatabase.RecordWithOffset> searchSalaryGreaterThan(double threshold) throws IOException {
        List<FileDatabase.RecordWithOffset> out = new ArrayList<>();
        if (salaryIndex == null) {
            // fallback: full scan
            for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
                if (rw.record != null && rw.record.getSalary() > threshold) out.add(rw);
            }
            return out;
        }
        long startKey = HashUtil.doubleToSortableLong(threshold);
        // Use range scan from startKey to Long.MAX_VALUE and filter exact > threshold
        List<Long> heads = salaryIndex.rangeGet(startKey, Long.MAX_VALUE);
        for (Long off : heads) {
            EmployeeRecord r = fileDb.readRecord(off);
            if (r != null && r.getSalary() > threshold) out.add(new FileDatabase.RecordWithOffset(off, r));
        }
        return out;
    }

    /**
     * Rebuild the salary secondary index from the data file. Useful after changing key format.
     */
    public void rebuildSalaryIndex() throws IOException {
        if (fileDb == null) throw new IOException("Database not open");
        // close existing salary index
        if (salaryIndex != null) {
            salaryIndex.close();
            salaryIndex = null;
        }
        // derive indexes directory
        if (indexesDir == null) {
            String basePath = null;
            if (dataFile != null) basePath = dataFile.getAbsolutePath().replaceAll("\\.data$", "");
            if (basePath != null) indexesDir = new File(basePath + ".indexes");
        }
        if (indexesDir == null || !indexesDir.exists()) {
            if (indexesDir != null && !indexesDir.mkdirs()) {
                throw new IOException("Failed to create indexes directory: " + indexesDir.getAbsolutePath());
            }
        }
        File idx = new File(indexesDir, "salary.index");
        File lst = new File(indexesDir, "salary.list");
        if (idx.exists() && !idx.delete()) throw new IOException("Failed to remove salary index file: " + idx.getAbsolutePath());
        if (lst.exists() && !lst.delete()) throw new IOException("Failed to remove salary list file: " + lst.getAbsolutePath());
        salaryIndex = new SecondaryIndex(idx, lst, true);
        // repopulate
        for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
            EmployeeRecord r = rw.record;
            if (r == null) continue;
            long key = HashUtil.doubleToSortableLong(r.getSalary());
            salaryIndex.add(key, rw.offset);
        }
    }

    /**
     * Open an existing database (or create if missing).
     */
    public void open(String basePath) throws IOException {
        closeIfOpen();
        // Use existing or create indexes directory
        indexesDir = new File(basePath + ".indexes");
        if (!indexesDir.exists()) {
            if (!indexesDir.mkdirs()) {
                throw new IOException("Failed to create indexes directory: " + indexesDir.getAbsolutePath());
            }
        }
        
        dataFile = new File(basePath + ".data");
        indexFile = new File(basePath + ".index");
        fileDb = new FileDatabase(dataFile);
        fileDb.open();
        btree = new BTree(indexFile, false);
        // open secondary indexes (create files if missing)
        surnameIndex = new SecondaryIndex(new File(indexesDir, "surname.index"), new File(indexesDir, "surname.list"), false);
        departmentIndex = new SecondaryIndex(new File(indexesDir, "department.index"), new File(indexesDir, "department.list"), false);
        salaryIndex = new SecondaryIndex(new File(indexesDir, "salary.index"), new File(indexesDir, "salary.list"), false);
        phoneIndex = new SecondaryIndex(new File(indexesDir, "phone.index"), new File(indexesDir, "phone.list"), false);
        compositeIndex = new SecondaryIndex(new File(indexesDir, "composite.index"), new File(indexesDir, "composite.list"), false);
    }

    private void closeIfOpen() throws IOException {
        if (btree != null) {
            btree.close();
            btree = null;
        }
        if (fileDb != null) {
            fileDb.close();
            fileDb = null;
        }
        if (surnameIndex != null) { surnameIndex.close(); surnameIndex = null; }
        if (departmentIndex != null) { departmentIndex.close(); departmentIndex = null; }
        if (salaryIndex != null) { salaryIndex.close(); salaryIndex = null; }
        if (phoneIndex != null) { phoneIndex.close(); phoneIndex = null; }
        if (compositeIndex != null) { compositeIndex.close(); compositeIndex = null; }
    }

    public void close() throws IOException {
        closeIfOpen();
    }

    /**
     * Check if database is currently open and ready for operations.
     */
    public boolean isOpen() {
        return fileDb != null && btree != null;
    }

    /**
     * Add an employee record. The id is auto-generated as (maxKey+1).
     */
    public boolean addEmployee(EmployeeRecord r) throws IOException {
        // composite uniqueness check (name,surname,department,salary,phone)
        if (isDuplicateCompositeFull(r)) {
            return false;
        }
        // auto-generate id
        long max = btree.getMaxKey();
        int newId = (int) (max + 1);
        r.setId(newId);
        long offset = fileDb.appendRecord(r);
        boolean inserted = btree.insert((long) r.getId(), offset);
        if (!inserted) {
            // rollback
            fileDb.deleteRecord(offset);
            return false;
        }
        // update secondary indexes
        try {
            long surnameHash = HashUtil.hash64(r.getSurname());
            long deptHash = HashUtil.hash64(r.getDepartment());
            long phoneHash = HashUtil.hash64(r.getPhoneNumber());
            long salaryKey = HashUtil.doubleToSortableLong(r.getSalary());
            if (surnameIndex != null) surnameIndex.add(surnameHash, offset);
            if (departmentIndex != null) departmentIndex.add(deptHash, offset);
            if (salaryIndex != null) salaryIndex.add(salaryKey, offset);
            if (phoneIndex != null) phoneIndex.add(phoneHash, offset);
            // composite
            String comp = (r.getName() == null ? "" : r.getName()) + "|" + (r.getSurname() == null ? "" : r.getSurname()) + "|" + (r.getDepartment() == null ? "" : r.getDepartment()) + "|" + r.getSalary() + "|" + (r.getPhoneNumber() == null ? "" : r.getPhoneNumber());
            long compHash = HashUtil.hash64(comp);
            if (compositeIndex != null) compositeIndex.add(compHash, offset);
        } catch (Exception ex) {
            // ignore secondary index failures for now (could log)
        }
        return true;
    }

    /**
     * Check duplicate composite for full EmployeeRecord (name|surname|department|salary|phone)
     */
    public boolean isDuplicateCompositeFull(EmployeeRecord r) throws IOException {
        String name = r.getName() == null ? "" : r.getName();
        String surname = r.getSurname() == null ? "" : r.getSurname();
        String dept = r.getDepartment() == null ? "" : r.getDepartment();
        String phone = r.getPhoneNumber() == null ? "" : r.getPhoneNumber();
        double salary = r.getSalary();
        String composite = name + "|" + surname + "|" + dept + "|" + salary + "|" + phone;
        long h = HashUtil.hash64(composite);
        if (compositeIndex == null) {
            // fallback scan
            for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
                EmployeeRecord er = rw.record;
                String comp2 = (er.getName() == null ? "" : er.getName()) + "|" + (er.getSurname() == null ? "" : er.getSurname()) + "|" + (er.getDepartment() == null ? "" : er.getDepartment()) + "|" + er.getSalary() + "|" + (er.getPhoneNumber() == null ? "" : er.getPhoneNumber());
                if (HashUtil.hash64(comp2) == h) return true;
            }
            return false;
        }
        return !compositeIndex.get(h).isEmpty();
    }

    /**
     * Check if a record with same (name,surname,phone) exists. Name/surname comparisons are case-insensitive.
     */
    public boolean isDuplicateComposite(String name, String surname, String phone) throws IOException {
        // Use compositeIndex to check uniqueness: composite = name|surname|department|salary|phone
        String n = name == null ? "" : name.trim();
        String s = surname == null ? "" : surname.trim();
        String p = phone == null ? "" : phone.trim();
        String composite = n.toLowerCase() + "|" + s.toLowerCase() + "|" + p;
        long h = HashUtil.hash64(composite);
        if (compositeIndex == null) {
            // fallback to scanAll if index missing
            for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
                EmployeeRecord er = rw.record;
                String en = er.getName() == null ? "" : er.getName().trim().toLowerCase();
                String es = er.getSurname() == null ? "" : er.getSurname().trim().toLowerCase();
                String ep = er.getPhoneNumber() == null ? "" : er.getPhoneNumber().trim();
                if (en.equals(n.toLowerCase()) && es.equals(s.toLowerCase()) && ep.equals(p)) return true;
            }
            return false;
        }
        return !compositeIndex.get(h).isEmpty();
    }

    public EmployeeRecord getByKey(int key) throws IOException {
        long offset = btree.search((long) key);
        if (offset == -1L) return null;
        return fileDb.readRecord(offset);
    }

    public boolean deleteByKey(int key) throws IOException {
        long offset = btree.search((long) key);
        if (offset == -1L) return false;
        // read record to remove secondary index entries
        EmployeeRecord rec = fileDb.readRecord(offset);
        try {
            if (rec != null) {
                long surnameHash = HashUtil.hash64(rec.getSurname());
                long deptHash = HashUtil.hash64(rec.getDepartment());
                long phoneHash = HashUtil.hash64(rec.getPhoneNumber());
                long salaryKey = HashUtil.doubleToSortableLong(rec.getSalary());
                if (surnameIndex != null) surnameIndex.remove(surnameHash, offset);
                if (departmentIndex != null) departmentIndex.remove(deptHash, offset);
                if (salaryIndex != null) salaryIndex.remove(salaryKey, offset);
                if (phoneIndex != null) phoneIndex.remove(phoneHash, offset);
                String comp = (rec.getName() == null ? "" : rec.getName()) + "|" + (rec.getSurname() == null ? "" : rec.getSurname()) + "|" + (rec.getDepartment() == null ? "" : rec.getDepartment()) + "|" + rec.getSalary() + "|" + (rec.getPhoneNumber() == null ? "" : rec.getPhoneNumber());
                long compHash = HashUtil.hash64(comp);
                if (compositeIndex != null) compositeIndex.remove(compHash, offset);
            }
        } catch (Exception ex) {
            // ignore secondary index removal errors for now
        }
        fileDb.deleteRecord(offset);
        btree.delete((long) key);
        return true;
    }

    /**
     * Delete records matching a non-key field. Field names: name, age, balance, active
     * Returns number of deleted records.
     */
    public int deleteByNonKey(String field, String value) throws IOException {
        List<FileDatabase.RecordWithOffset> found = searchByNonKey(field, value);
        int deleted = 0;
        for (FileDatabase.RecordWithOffset rw : found) {
            int id = rw.record.getId();
            if (deleteByKey(id)) deleted++;
        }
        return deleted;
    }

    /**
     * Search by non-key field — returns matching records with offsets (linear scan).
     */
    public List<FileDatabase.RecordWithOffset> searchByNonKey(String field, String value) throws IOException {
        List<FileDatabase.RecordWithOffset> out = new ArrayList<>();
        String f = field.toLowerCase();
        if (f.equals("name")) {
            // name is not indexed, fallback to full scan
            for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
                EmployeeRecord r = rw.record;
                if (r.getName() != null && r.getName().toLowerCase().contains(value.toLowerCase())) out.add(rw);
            }
            return out;
        }
        if (f.equals("surname")) {
            long h = HashUtil.hash64(value);
            // Note: exact-match on hashed surname (user previously used contains). We use exact match semantics.
            List<Long> offs = surnameIndex.get(h);
            for (Long off : offs) {
                EmployeeRecord r = fileDb.readRecord(off);
                if (r != null) out.add(new FileDatabase.RecordWithOffset(off, r));
            }
            return out;
        }
        if (f.equals("department")) {
            long h = HashUtil.hash64(value);
            List<Long> offs = departmentIndex.get(h);
            for (Long off : offs) {
                EmployeeRecord r = fileDb.readRecord(off);
                if (r != null) out.add(new FileDatabase.RecordWithOffset(off, r));
            }
            return out;
        }
        if (f.equals("salary")) {
            if (value == null) return out;
            String v = value.trim();
            try {
                if (v.startsWith(">")) {
                    double num = Double.parseDouble(v.substring(1).trim());
                    long minKey = HashUtil.doubleToSortableLong(num + Double.MIN_VALUE);
                    long maxKey = Long.MAX_VALUE;
                    List<Long> heads = salaryIndex.rangeGet(minKey, maxKey);
                    for (Long off : heads) {
                        EmployeeRecord r = fileDb.readRecord(off);
                        if (r != null && r.getSalary() > num) out.add(new FileDatabase.RecordWithOffset(off, r));
                    }
                } else if (v.startsWith("<")) {
                    double num = Double.parseDouble(v.substring(1).trim());
                    long minKey = Long.MIN_VALUE;
                    long maxKey = HashUtil.doubleToSortableLong(num - Double.MIN_VALUE);
                    List<Long> heads = salaryIndex.rangeGet(minKey, maxKey);
                    for (Long off : heads) {
                        EmployeeRecord r = fileDb.readRecord(off);
                        if (r != null && r.getSalary() < num) out.add(new FileDatabase.RecordWithOffset(off, r));
                    }
                } else {
                    double num = Double.parseDouble(v);
                    long key = HashUtil.doubleToSortableLong(num);
                    List<Long> offs = salaryIndex.get(key);
                    for (Long off : offs) {
                        EmployeeRecord r = fileDb.readRecord(off);
                        if (r != null && Double.compare(r.getSalary(), num) == 0) out.add(new FileDatabase.RecordWithOffset(off, r));
                    }
                }
            } catch (NumberFormatException ex) {
                // ignore
            }
            return out;
        }
        if (f.equals("phone") || f.equals("phonenumber")) {
            long h = HashUtil.hash64(value);
            List<Long> offs = phoneIndex.get(h);
            for (Long off : offs) {
                EmployeeRecord r = fileDb.readRecord(off);
                if (r != null) out.add(new FileDatabase.RecordWithOffset(off, r));
            }
            return out;
        }
        // fallback: full scan
        for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
            EmployeeRecord r = rw.record;
            if (r == null) continue;
            if (f.equals("surname") && r.getSurname() != null && r.getSurname().toLowerCase().contains(value.toLowerCase())) out.add(rw);
        }
        return out;
    }

    /**
     * Update record at key. If primary key changes, preserves uniqueness by checking B-Tree.
     */
    public boolean updateRecord(int oldKey, EmployeeRecord newRecord) throws IOException {
        long offset = btree.search(oldKey);
        if (offset == -1L) return false;
        // id is read-only; ensure newRecord.id == oldKey
        if (newRecord.getId() != oldKey) return false;
        fileDb.updateRecord(offset, newRecord);
        return true;
    }

    /**
     * Return all records for GUI display (temporary load). Caller must not assume this stays in memory.
     */
    public List<FileDatabase.RecordWithOffset> getAllRecords() throws IOException {
        return fileDb.scanAll();
    }

    /**
     * Export DB to CSV (UTF-8). Fields: id,name,surname,department,salary,phoneNumber
     */
    public void exportToCsv(File csvFile) throws IOException {
        try (BufferedWriter w = new BufferedWriter(new FileWriter(csvFile))) {
            w.write("id,name,surname,department,salary,phoneNumber\n");
            for (FileDatabase.RecordWithOffset rw : fileDb.scanAll()) {
                EmployeeRecord r = rw.record;
                w.write(r.getId() + "," + escapeCsv(r.getName()) + "," + escapeCsv(r.getSurname()) + "," + escapeCsv(r.getDepartment()) + "," + r.getSalary() + "," + escapeCsv(r.getPhoneNumber()) + "\n");
            }
        }
    }

    private String escapeCsv(String s) {
        if (s == null) return "";
        boolean needQuotes = s.contains(",") || s.contains("\n") || s.contains("\"");
        String out = s.replace("\"", "\"\"");
        if (needQuotes) return "\"" + out + "\"";
        return out;
    }

    /**
     * Import CSV into DB. Expects header: id,name,surname,department,salary,phoneNumber
     * The id column is ignored; new ids are auto-generated.
     */
    public int importFromCsv(File csvFile) throws IOException {
        int inserted = 0;
        try (BufferedReader r = new BufferedReader(new FileReader(csvFile))) {
            String header = r.readLine();
            if (header == null) return 0;
            String line;
            while ((line = r.readLine()) != null) {
                if (line.trim().isEmpty()) continue;
                String[] fields = parseCsvLine(line);
                if (fields.length < 6) continue;
                try {
                    String name = fields[1].trim();
                    String surname = fields[2].trim();
                    String department = fields[3].trim();
                    String salaryStr = fields[4].trim();
                    if (salaryStr.isEmpty()) continue;
                    double salary = Double.parseDouble(salaryStr);
                    String phone = fields[5].trim();
                    // skip duplicates
                    if (isDuplicateComposite(name, surname, phone)) continue;
                    EmployeeRecord rec = new EmployeeRecord(0, name, surname, department, salary, phone);
                    if (addEmployee(rec)) inserted++;
                } catch (NumberFormatException ex) {
                    // skip invalid numeric row
                }
            }
        }
        return inserted;
    }

    // Simple CSV parser supporting quoted fields
    private String[] parseCsvLine(String line) {
        List<String> fields = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean inQuotes = false;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < line.length() && line.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    cur.append(c);
                }
            } else {
                if (c == '"') {
                    inQuotes = true;
                } else if (c == ',') {
                    fields.add(cur.toString());
                    cur.setLength(0);
                } else {
                    cur.append(c);
                }
            }
        }
        fields.add(cur.toString());
        return fields.toArray(new String[0]);
    }

    /**
     * Create a unified backup file (.backup) containing header + data bytes + index bytes.
     */
    public void createBackup(File backupFile) throws IOException {
        BackupManager.createBackup(dataFile, indexFile, backupFile);
    }

    /**
     * Restore database from a unified .backup file. Overwrites the current .data and .index files.
     */
    public void restoreFromBackup(File backupFile) throws IOException {
        closeIfOpen();
        BackupManager.restoreBackup(backupFile, dataFile, indexFile);
        // reopen files and reload index
        fileDb = new FileDatabase(dataFile);
        fileDb.open();
        btree = new BTree(indexFile, false);
    }

    /**
     * Clear the entire database: truncate data file and recreate empty B-Tree index.
     */
    public void clearDatabase() throws IOException {
        // close any open handles
        closeIfOpen();
        // truncate data file
        fileDb = new FileDatabase(dataFile);
        fileDb.createNew(); // creates/truncates and opens
        // remove existing index file then create new B-Tree
        if (indexFile.exists()) {
            if (!indexFile.delete()) {
                throw new IOException("Failed to remove index file: " + indexFile.getAbsolutePath());
            }
        }
        btree = new BTree(indexFile, true);
        // Also remove and recreate secondary indexes in .indexes directory
        if (indexesDir == null) {
            String basePath = null;
            if (dataFile != null) basePath = dataFile.getAbsolutePath().replaceAll("\\.data$", "");
            if (basePath != null) indexesDir = new File(basePath + ".indexes");
        }
        if (indexesDir != null && indexesDir.exists()) {
            String[] fields = new String[] {"surname", "department", "salary", "phone", "composite"};
            for (String f : fields) {
                File idx = new File(indexesDir, f + ".index");
                File lst = new File(indexesDir, f + ".list");
                if (idx.exists() && !idx.delete()) {
                    throw new IOException("Failed to remove secondary index file: " + idx.getAbsolutePath());
                }
                if (lst.exists() && !lst.delete()) {
                    throw new IOException("Failed to remove secondary list file: " + lst.getAbsolutePath());
                }
                // recreate empty secondary index and keep it open
                SecondaryIndex si = new SecondaryIndex(idx, lst, true);
                if (f.equals("surname")) surnameIndex = si;
                else if (f.equals("department")) departmentIndex = si;
                else if (f.equals("salary")) salaryIndex = si;
                else if (f.equals("phone")) phoneIndex = si;
                else if (f.equals("composite")) compositeIndex = si;
            }
        }
    }
}
