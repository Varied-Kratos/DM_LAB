package db;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileChannel;
import java.util.ArrayList;
import java.util.List;

/**
 * Low-level file-backed database storing fixed-size EmployeeRecord instances.
 * All operations work directly on the data file and return/accept file offsets for random access.
 *
 * Deleted records are represented by setting the primary key (`id`) to 0 (tombstone).
 */
public class FileDatabase {
    private final File file;
    private RandomAccessFile raf;

    public FileDatabase(File file) {
        this.file = file;
    }

    /** Create a new data file (overwrites if exists). */
    public void createNew() throws IOException {
        if (raf != null) close();
        try (FileOutputStream fos = new FileOutputStream(file, false)) {
            // truncate
            fos.getChannel().truncate(0);
        }
        raf = new RandomAccessFile(file, "rw");
    }

    /** Open existing file (creates if missing). */
    public void open() throws IOException {
        if (raf != null) return;
        if (!file.exists()) {
            createNew();
            return;
        }
        raf = new RandomAccessFile(file, "rw");
    }

    /** Close underlying file. */
    public void close() throws IOException {
        if (raf != null) {
            raf.close();
            raf = null;
        }
    }

    /** Delete the data file from disk. */
    public boolean deleteFile() throws IOException {
        close();
        return file.delete();
    }

    /** Clear the data file (truncate to zero). */
    public void clear() throws IOException {
        if (raf != null) raf.setLength(0);
        else {
            try (FileOutputStream fos = new FileOutputStream(file, false)) {
                fos.getChannel().truncate(0);
            }
        }
    }

    /** Append a record to the end of file. Returns the byte offset where the record was written. */
    public synchronized long appendRecord(EmployeeRecord r) throws IOException {
        ensureOpen();
        long offset = raf.length();
        raf.seek(offset);
        raf.write(r.toBytes());
        return offset;
    }

    /** Read a record at given byte offset. */
    public synchronized EmployeeRecord readRecord(long offset) throws IOException {
        ensureOpen();
        if (offset < 0 || offset + EmployeeRecord.RECORD_SIZE > raf.length()) return null;
        raf.seek(offset);
        byte[] data = new byte[EmployeeRecord.RECORD_SIZE];
        raf.readFully(data);
        EmployeeRecord r = EmployeeRecord.fromBytes(data);
        if (r.getId() == 0) return null; // tombstone
        return r;
    }

    /** Update an existing record at given offset. Overwrites the bytes. */
    public synchronized void updateRecord(long offset, EmployeeRecord r) throws IOException {
        ensureOpen();
        if (offset < 0 || offset + EmployeeRecord.RECORD_SIZE > raf.length()) throw new IOException("Invalid offset");
        raf.seek(offset);
        raf.write(r.toBytes());
    }

    /** Mark record at offset as deleted (tombstone). */
    public synchronized void deleteRecord(long offset) throws IOException {
        ensureOpen();
        if (offset < 0 || offset + EmployeeRecord.RECORD_SIZE > raf.length()) throw new IOException("Invalid offset");
        raf.seek(offset);
        // read record, set id to 0 and write back
        byte[] data = new byte[EmployeeRecord.RECORD_SIZE];
        raf.readFully(data);
        EmployeeRecord r = EmployeeRecord.fromBytes(data);
        r.setId(0);
        raf.seek(offset);
        raf.write(r.toBytes());
    }

    /**
     * Scan the entire file and return a list of (offset, Record) for active records.
     * This method reads records sequentially but does not keep index in memory; caller may use results for GUI view.
     */
    public synchronized List<RecordWithOffset> scanAll() throws IOException {
        ensureOpen();
        List<RecordWithOffset> out = new ArrayList<>();
        long len = raf.length();
        long pos = 0;
        raf.seek(0);
        byte[] buf = new byte[EmployeeRecord.RECORD_SIZE];
        while (pos + EmployeeRecord.RECORD_SIZE <= len) {
            raf.readFully(buf);
            EmployeeRecord r = EmployeeRecord.fromBytes(buf);
            if (r.getId() != 0) {
                out.add(new RecordWithOffset(pos, r));
            }
            pos += EmployeeRecord.RECORD_SIZE;
        }
        return out;
    }

    /** Backup data file to destination (copies bytes). */
    public synchronized void backupTo(File dest) throws IOException {
        ensureOpen();
        try (FileInputStream fis = new FileInputStream(file);
             FileOutputStream fos = new FileOutputStream(dest);
             FileChannel src = fis.getChannel();
             FileChannel dst = fos.getChannel()) {
            src.transferTo(0, src.size(), dst);
        }
    }

    /** Restore data file from backup (overwrites current file). */
    public synchronized void restoreFrom(File backup) throws IOException {
        close();
        try (FileInputStream fis = new FileInputStream(backup);
             FileOutputStream fos = new FileOutputStream(file, false);
             FileChannel src = fis.getChannel();
             FileChannel dst = fos.getChannel()) {
            dst.truncate(0);
            src.transferTo(0, src.size(), dst);
        }
        open();
    }

    private void ensureOpen() throws IOException {
        if (raf == null) open();
    }

    public static class RecordWithOffset {
        public final long offset;
        public final EmployeeRecord record;

        public RecordWithOffset(long offset, EmployeeRecord record) {
            this.offset = offset;
            this.record = record;
        }
    }
}
