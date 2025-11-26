package db;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * Fixed-size binary Record stored in the data file.
 * Layout (fixed 128 bytes):
 * - id (int): 4 bytes (PRIMARY KEY, unique)
 * - name: fixed-length UTF-8 bytes, NAME_BYTES (100 bytes)
 * - age (int): 4 bytes
 * - balance (double): 8 bytes
 * - active (byte): 1 byte (0/1)
 * - padding: remaining bytes to reach 128 bytes
 *
 * All records are exactly RECORD_SIZE bytes, allowing random-access by offset.
 */
public class Record {
    public static final int RECORD_SIZE = 128;
    public static final int NAME_BYTES = 100;

    private int id; // primary key
    private String name; // variable but stored in fixed NAME_BYTES
    private int age;
    private double balance;
    private boolean active;

    public Record() {
        this.id = 0;
        this.name = "";
        this.age = 0;
        this.balance = 0.0;
        this.active = false;
    }

    public Record(int id, String name, int age, double balance, boolean active) {
        this.id = id;
        this.name = name == null ? "" : name;
        this.age = age;
        this.balance = balance;
        this.active = active;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public int getAge() { return age; }
    public double getBalance() { return balance; }
    public boolean isActive() { return active; }

    public void setId(int id) { this.id = id; }
    public void setName(String name) { this.name = name; }
    public void setAge(int age) { this.age = age; }
    public void setBalance(double balance) { this.balance = balance; }
    public void setActive(boolean active) { this.active = active; }

    /**
     * Serialize this record to exactly RECORD_SIZE bytes.
     */
    public byte[] toBytes() {
        ByteBuffer buf = ByteBuffer.allocate(RECORD_SIZE);
        buf.putInt(id);

        // name as fixed-size byte array (UTF-8), truncated or zero-padded
        byte[] nameBytes = name.getBytes(StandardCharsets.UTF_8);
        int toCopy = Math.min(nameBytes.length, NAME_BYTES);
        buf.put(nameBytes, 0, toCopy);
        if (toCopy < NAME_BYTES) {
            buf.put(new byte[NAME_BYTES - toCopy]);
        }

        buf.putInt(age);
        buf.putDouble(balance);
        buf.put((byte) (active ? 1 : 0));

        // remaining padding
        int remaining = RECORD_SIZE - (4 + NAME_BYTES + 4 + 8 + 1);
        if (remaining > 0) buf.put(new byte[remaining]);

        return buf.array();
    }

    /**
     * Deserialize a record from a RECORD_SIZE byte array.
     */
    public static Record fromBytes(byte[] data) {
        if (data.length != RECORD_SIZE) throw new IllegalArgumentException("Invalid record size");
        ByteBuffer buf = ByteBuffer.wrap(data);
        Record r = new Record();
        r.id = buf.getInt();

        byte[] nameBytes = new byte[NAME_BYTES];
        buf.get(nameBytes);
        // trim trailing zeros
        int len = NAME_BYTES;
        while (len > 0 && nameBytes[len - 1] == 0) len--;
        r.name = new String(nameBytes, 0, len, StandardCharsets.UTF_8);

        r.age = buf.getInt();
        r.balance = buf.getDouble();
        r.active = buf.get() == 1;
        // remaining padding ignored
        return r;
    }

    @Override
    public String toString() {
        return String.format("Record{id=%d, name='%s', age=%d, balance=%.2f, active=%s}",
                id, name, age, balance, active);
    }
}
