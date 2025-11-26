package btree;

import java.nio.ByteBuffer;
import java.util.Arrays;

/**
 * BTreeNode stored in a fixed-size block in an index file.
 * This implementation stores keys (long) and corresponding file values (long).
 * Children are stored as int node IDs (index of block), where 0 means null (no child).
 *
 * Layout (in bytes) for a block (blockSize = 4096):
 * - isLeaf: 1
 * - padding: 3
 * - numKeys: 4
 * - nodeId: 4
 * - keys: (2*t-1) * 4
 * - offsets: (2*t-1) * 8
 * - children: (2*t) * 4
 * The rest is unused padding.
 */
public class BTreeNode {
    public static final int BLOCK_SIZE = 4096;
    // minimum degree. Controls branching factor. Choose 32 so node fits comfortably in BLOCK_SIZE.
    public static final int T = 32;

    public final int maxKeys = 2 * T - 1;
    public final int maxChildren = 2 * T;

    public int nodeId; // block index in file (1-based; 0 reserved)
    public boolean isLeaf;
    public int numKeys;
    public long[] keys;
    // values store the associated value for the key; semantics depend on index (offset or listHead)
    public long[] values;
    // children store nodeIds (ints). 0 means null/none.
    public int[] children;

    public BTreeNode(int nodeId, boolean isLeaf) {
        this.nodeId = nodeId;
        this.isLeaf = isLeaf;
        this.numKeys = 0;
        this.keys = new long[maxKeys];
        this.values = new long[maxKeys];
        Arrays.fill(this.values, -1L);
        this.children = new int[maxChildren];
    }

    // Serialize this node into exactly BLOCK_SIZE bytes
    public byte[] toBytes() {
        ByteBuffer buf = ByteBuffer.allocate(BLOCK_SIZE);
        buf.put((byte) (isLeaf ? 1 : 0));
        buf.put(new byte[3]); // padding
        buf.putInt(numKeys);
        buf.putInt(nodeId);

        // keys (long)
        for (int i = 0; i < maxKeys; i++) {
            buf.putLong(keys[i]);
        }
        // values
        for (int i = 0; i < maxKeys; i++) {
            buf.putLong(values[i]);
        }
        // children
        for (int i = 0; i < maxChildren; i++) {
            buf.putInt(children[i]);
        }

        // rest is padding, ByteBuffer already sized BLOCK_SIZE
        return buf.array();
    }

    // Deserialize a node from BLOCK_SIZE bytes
    public static BTreeNode fromBytes(byte[] data) {
        ByteBuffer buf = ByteBuffer.wrap(data);
        boolean leaf = buf.get() == 1;
        buf.get(new byte[3]);
        int nKeys = buf.getInt();
        int nodeId = buf.getInt();

        BTreeNode node = new BTreeNode(nodeId, leaf);
        node.numKeys = nKeys;
        for (int i = 0; i < node.maxKeys; i++) {
            node.keys[i] = buf.getLong();
        }
        for (int i = 0; i < node.maxKeys; i++) {
            node.values[i] = buf.getLong();
        }
        for (int i = 0; i < node.maxChildren; i++) {
            node.children[i] = buf.getInt();
        }
        return node;
    }

    // Utility: find first index >= key
    public int findKeyIndex(long key) {
        int i = 0;
        while (i < numKeys && key > keys[i]) i++;
        return i;
    }
}
