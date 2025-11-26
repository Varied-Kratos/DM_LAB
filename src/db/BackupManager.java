package db;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;

/**
 * BackupManager implements the unified .backup file format described in the project.
 * Format:
 * [HEADER]
 * - magic (8 bytes) = "BDBACKUP"
 * - version (4 bytes int)
 * - dataSize (8 bytes long)
 * - indexSize (8 bytes long)
 *
 * [DATA BYTES]
 * raw bytes of .data
 *
 * [INDEX BYTES]
 * raw bytes of .index
 */
public class BackupManager {
    private static final byte[] MAGIC = "BDBACKUP".getBytes();
    private static final int VERSION = 1;

    public static void createBackup(File dataFile, File indexFile, File backupFile) throws IOException {
        long dataSize = dataFile.exists() ? dataFile.length() : 0L;
        long indexSize = indexFile.exists() ? indexFile.length() : 0L;

        try (FileOutputStream fos = new FileOutputStream(backupFile);
             FileChannel out = fos.getChannel()) {
            // header
            ByteBuffer header = ByteBuffer.allocate(8 + 4 + 8 + 8);
            byte[] magicPadded = new byte[8];
            System.arraycopy(MAGIC, 0, magicPadded, 0, Math.min(MAGIC.length, 8));
            header.put(magicPadded);
            header.putInt(VERSION);
            header.putLong(dataSize);
            header.putLong(indexSize);
            header.flip();
            out.write(header);

            // append data file
            if (dataSize > 0) {
                try (FileInputStream fis = new FileInputStream(dataFile);
                     FileChannel src = fis.getChannel()) {
                    src.transferTo(0, src.size(), out);
                }
            }

            // append index file
            if (indexSize > 0) {
                try (FileInputStream fis = new FileInputStream(indexFile);
                     FileChannel src = fis.getChannel()) {
                    src.transferTo(0, src.size(), out);
                }
            }
        }
    }

    public static void restoreBackup(File backupFile, File dataFile, File indexFile) throws IOException {
        try (FileInputStream fis = new FileInputStream(backupFile);
             FileChannel in = fis.getChannel()) {
            // read header
            ByteBuffer header = ByteBuffer.allocate(8 + 4 + 8 + 8);
            in.read(header);
            header.flip();
            byte[] magicBuf = new byte[8];
            header.get(magicBuf);
            String magic = new String(magicBuf).trim();
            if (!magic.startsWith(new String(MAGIC).trim())) throw new IOException("Invalid backup file (magic mismatch)");
            int ver = header.getInt();
            if (ver != VERSION) throw new IOException("Unsupported backup version: " + ver);
            long dataSize = header.getLong();
            long indexSize = header.getLong();

            // read dataSize bytes and write to dataFile
            try (FileOutputStream fos = new FileOutputStream(dataFile, false);
                 FileChannel outData = fos.getChannel()) {
                outData.truncate(0);
                long toTransfer = dataSize;
                long pos = in.position();
                while (toTransfer > 0) {
                    long moved = in.transferTo(pos, Math.min(toTransfer, 8 * 1024 * 1024), outData);
                    if (moved <= 0) break;
                    pos += moved;
                    toTransfer -= moved;
                }
            }

            // read indexSize bytes and write to indexFile
            try (FileOutputStream fos2 = new FileOutputStream(indexFile, false);
                 FileChannel outIndex = fos2.getChannel()) {
                outIndex.truncate(0);
                long toTransfer = indexSize;
                long pos = in.position() + dataSize;
                while (toTransfer > 0) {
                    long moved = in.transferTo(pos, Math.min(toTransfer, 8 * 1024 * 1024), outIndex);
                    if (moved <= 0) break;
                    pos += moved;
                    toTransfer -= moved;
                }
            }
        }
    }
}
