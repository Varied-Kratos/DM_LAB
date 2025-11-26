package db;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;

/**
 * EmployeeRecord represents a bank employee stored as a fixed-size 152-byte binary record.
 * Fields and layout:
 * - id (int)                         : 4 bytes
 * - name (UTF-8 fixed 40 bytes)      : 40 bytes
 * - surname (UTF-8 fixed 40 bytes)   : 40 bytes
 * - department (UTF-8 fixed 40 bytes): 40 bytes
 * - salary (double)                  : 8 bytes
 * - phoneNumber (UTF-8 fixed 20 bytes):20 bytes
 * Total = 152 bytes.
 *
 * id == 0 indicates a deleted/tombstone record.
 */
public class EmployeeRecord {
    public static final int NAME_BYTES = 40;
    public static final int SURNAME_BYTES = 40;
    public static final int DEPT_BYTES = 40;
    public static final int PHONE_BYTES = 20;
    public static final int RECORD_SIZE = 4 + NAME_BYTES + SURNAME_BYTES + DEPT_BYTES + 8 + PHONE_BYTES;

    private int id;
    private String name;
    private String surname;
    private String department;
    private double salary;
    private String phoneNumber;

    public EmployeeRecord() {
        this.id = 0;
        this.name = "";
        this.surname = "";
        this.department = "";
        this.salary = 0.0;
        this.phoneNumber = "";
    }

    public EmployeeRecord(int id, String name, String surname, String department, double salary, String phoneNumber) {
        this.id = id;
        this.name = name == null ? "" : name;
        this.surname = surname == null ? "" : surname;
        this.department = department == null ? "" : department;
        this.salary = salary;
        this.phoneNumber = phoneNumber == null ? "" : phoneNumber;
    }

    public int getId() { return id; }
    public String getName() { return name; }
    public String getSurname() { return surname; }
    public String getDepartment() { return department; }
    public double getSalary() { return salary; }
    public String getPhoneNumber() { return phoneNumber; }

    public void setId(int id) { this.id = id; }
    public void setName(String name) { this.name = name; }
    public void setSurname(String surname) { this.surname = surname; }
    public void setDepartment(String department) { this.department = department; }
    public void setSalary(double salary) { this.salary = salary; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber; }

    public byte[] toBytes() {
        ByteBuffer buf = ByteBuffer.allocate(RECORD_SIZE);
        buf.putInt(id);

        putFixedString(buf, name, NAME_BYTES);
        putFixedString(buf, surname, SURNAME_BYTES);
        putFixedString(buf, department, DEPT_BYTES);

        buf.putDouble(salary);

        putFixedString(buf, phoneNumber, PHONE_BYTES);

        return buf.array();
    }

    public static EmployeeRecord fromBytes(byte[] data) {
        if (data.length != RECORD_SIZE) throw new IllegalArgumentException("Invalid record size");
        ByteBuffer buf = ByteBuffer.wrap(data);
        EmployeeRecord r = new EmployeeRecord();
        r.id = buf.getInt();

        r.name = getFixedString(buf, NAME_BYTES);
        r.surname = getFixedString(buf, SURNAME_BYTES);
        r.department = getFixedString(buf, DEPT_BYTES);

        r.salary = buf.getDouble();

        r.phoneNumber = getFixedString(buf, PHONE_BYTES);

        return r;
    }

    private static void putFixedString(ByteBuffer buf, String s, int len) {
        byte[] bytes = s.getBytes(StandardCharsets.UTF_8);
        int toCopy = Math.min(bytes.length, len);
        buf.put(bytes, 0, toCopy);
        if (toCopy < len) buf.put(new byte[len - toCopy]);
    }

    private static String getFixedString(ByteBuffer buf, int len) {
        byte[] bytes = new byte[len];
        buf.get(bytes);
        int l = len;
        while (l > 0 && bytes[l-1] == 0) l--;
        return new String(bytes, 0, l, StandardCharsets.UTF_8);
    }

    @Override
    public String toString() {
        return String.format("Employee{id=%d, name='%s', surname='%s', dept='%s', salary=%.2f, phone='%s'}",
                id, name, surname, department, salary, phoneNumber);
    }

}
