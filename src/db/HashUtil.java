package db;

/**
 * Simple stable 64-bit FNV-1a hash for UTF-8 strings.
 */
public class HashUtil {
    private static final long FNV_64_PRIME = 0x100000001b3L;
    private static final long FNV_64_OFFSET_BASIS = 0xcbf29ce484222325L;

    public static long hash64(String s) {
        if (s == null) return 0L;
        byte[] data = s.getBytes(java.nio.charset.StandardCharsets.UTF_8);
        long hash = FNV_64_OFFSET_BASIS;
        for (byte b : data) {
            hash ^= (b & 0xff);
            hash *= FNV_64_PRIME;
        }
        return hash;
    }

    /**
     * Convert double to sortable long such that natural long ordering corresponds to numeric ordering.
     */
    public static long doubleToSortableLong(double d) {
        long bits = Double.doubleToLongBits(d);
        if (bits < 0) bits = ~bits;
        else bits ^= 0x8000000000000000L;
        return bits;
    }
}
