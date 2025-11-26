package btree;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.ByteBuffer;

/**
 * File-backed B-Tree implementation storing (long key) -> (long value) pairs.
 * Nodes are stored in fixed-size blocks (BTreeNode.BLOCK_SIZE) in an index file.
 * The first block (block 0) is reserved for header containing root node id and next node id.
 *
 * This class implements search, insert (with split) and delete following standard B-Tree algorithms.
 */
public class BTree {
    private final File file;
    private RandomAccessFile raf;

    private int rootNodeId;
    private int nextNodeId;

    public BTree(File indexFile, boolean createNew) throws IOException {
        this.file = indexFile;
        if (createNew) {
            raf = new RandomAccessFile(file, "rw");
            initNew();
        } else {
            raf = new RandomAccessFile(file, "rw");
            loadHeader();
        }
    }

    private void initNew() throws IOException {
        // header (block 0) then nodes start at nodeId = 1
        rootNodeId = 1;
        nextNodeId = 2;
        // create root node
        BTreeNode root = new BTreeNode(rootNodeId, true);
        writeHeader();
        writeNode(root);
    }

    private void loadHeader() throws IOException {
        if (raf.length() < BTreeNode.BLOCK_SIZE) {
            // file too small, initialize
            initNew();
            return;
        }
        raf.seek(0);
        byte[] buf = new byte[BTreeNode.BLOCK_SIZE];
        raf.readFully(buf);
        ByteBuffer bb = ByteBuffer.wrap(buf);
        rootNodeId = bb.getInt();
        nextNodeId = bb.getInt();
        if (rootNodeId <= 0 || nextNodeId <= 1) {
            // assume empty/corrupt header -> init
            initNew();
        }
    }

    private void writeHeader() throws IOException {
        ByteBuffer bb = ByteBuffer.allocate(BTreeNode.BLOCK_SIZE);
        bb.putInt(rootNodeId);
        bb.putInt(nextNodeId);
        // rest is padding
        raf.seek(0);
        raf.write(bb.array());
    }

    private long nodeOffset(int nodeId) {
        // block 0 reserved for header
        return (long) nodeId * BTreeNode.BLOCK_SIZE;
    }

    private void ensureCapacityForNode(int nodeId) throws IOException {
        long needed = nodeOffset(nodeId) + BTreeNode.BLOCK_SIZE;
        if (raf.length() < needed) {
            raf.setLength(needed);
        }
    }

    public synchronized BTreeNode readNode(int nodeId) throws IOException {
        ensureCapacityForNode(nodeId);
        raf.seek(nodeOffset(nodeId));
        byte[] data = new byte[BTreeNode.BLOCK_SIZE];
        raf.readFully(data);
        return BTreeNode.fromBytes(data);
    }

    public synchronized void writeNode(BTreeNode node) throws IOException {
        ensureCapacityForNode(node.nodeId);
        raf.seek(nodeOffset(node.nodeId));
        raf.write(node.toBytes());
    }

    private synchronized int allocateNode(boolean isLeaf) throws IOException {
        int nid = nextNodeId++;
        BTreeNode node = new BTreeNode(nid, isLeaf);
        writeHeader();
        writeNode(node);
        return nid;
    }

    /**
     * Search for key. Returns associated value or -1 if not found.
     */
    public synchronized long search(long key) throws IOException {
        return searchInNode(rootNodeId, key);
    }

    private long searchInNode(int nodeId, long key) throws IOException {
        BTreeNode node = readNode(nodeId);
        int i = 0;
        while (i < node.numKeys && key > node.keys[i]) i++;
        if (i < node.numKeys && key == node.keys[i]) {
            return node.values[i];
        }
        if (node.isLeaf) return -1L;
        int childId = node.children[i];
        if (childId == 0) return -1L;
        return searchInNode(childId, key);
    }

    /**
     * Insert key->value. Returns true if inserted; false if key already exists.
     */
    public synchronized boolean insert(long key, long value) throws IOException {
        if (search(key) != -1L) return false; // reject duplicates
        BTreeNode root = readNode(rootNodeId);
        if (root.numKeys == root.maxKeys) {
            // root full -> split
            int sId = allocateNode(false);
            BTreeNode s = readNode(sId);
            s.isLeaf = false;
            s.numKeys = 0;
            s.children[0] = root.nodeId;
            // update root
            rootNodeId = s.nodeId;
            writeHeader();
            splitChild(s, 0, root);
            insertNonFull(s, key, value);
            writeNode(s);
        } else {
            insertNonFull(root, key, value);
            writeNode(root);
        }
        return true;
    }

    private void splitChild(BTreeNode parent, int index, BTreeNode y) throws IOException {
        // y is full; split into y and z
        int zId = allocateNode(y.isLeaf);
        BTreeNode z = readNode(zId);
        z.isLeaf = y.isLeaf;
        z.numKeys = BTreeNode.T - 1;

        // copy last T-1 keys of y to z
        for (int j = 0; j < BTreeNode.T - 1; j++) {
            z.keys[j] = y.keys[j + BTreeNode.T];
            z.values[j] = y.values[j + BTreeNode.T];
        }
        if (!y.isLeaf) {
            for (int j = 0; j < BTreeNode.T; j++) {
                z.children[j] = y.children[j + BTreeNode.T];
            }
        }
        y.numKeys = BTreeNode.T - 1;

        // shift parent's children and keys to make room
        for (int j = parent.numKeys; j >= index + 1; j--) {
            parent.children[j + 1] = parent.children[j];
        }
        parent.children[index + 1] = z.nodeId;

        for (int j = parent.numKeys - 1; j >= index; j--) {
            parent.keys[j + 1] = parent.keys[j];
            parent.values[j + 1] = parent.values[j];
        }

        // move middle key from y to parent
        parent.keys[index] = y.keys[BTreeNode.T - 1];
        parent.values[index] = y.values[BTreeNode.T - 1];
        parent.numKeys += 1;

        // write nodes back
        writeNode(y);
        writeNode(z);
        writeNode(parent);
    }

    private void insertNonFull(BTreeNode node, long key, long value) throws IOException {
        int i = node.numKeys - 1;
        if (node.isLeaf) {
            // shift to make space
            while (i >= 0 && key < node.keys[i]) {
                node.keys[i + 1] = node.keys[i];
                node.values[i + 1] = node.values[i];
                i--;
            }
            node.keys[i + 1] = key;
            node.values[i + 1] = value;
            node.numKeys += 1;
            writeNode(node);
        } else {
            while (i >= 0 && key < node.keys[i]) i--;
            i++;
            BTreeNode child = readNode(node.children[i]);
            if (child.numKeys == child.maxKeys) {
                splitChild(node, i, child);
                if (key > node.keys[i]) {
                    i++;
                }
            }
            BTreeNode next = readNode(node.children[i]);
            insertNonFull(next, key, value);
        }
    }

    /**
     * Delete a key from index. Returns true if deleted, false if not found.
     */
    public synchronized boolean delete(long key) throws IOException {
        if (search(key) == -1L) return false;
        deleteFromNode(rootNodeId, key);
        // if root has 0 keys and not leaf, make its first child the new root
        BTreeNode root = readNode(rootNodeId);
        if (!root.isLeaf && root.numKeys == 0) {
            int newRootId = root.children[0];
            rootNodeId = newRootId;
            writeHeader();
        }
        return true;
    }

    private void deleteFromNode(int nodeId, long key) throws IOException {
        BTreeNode node = readNode(nodeId);
        int idx = node.findKeyIndex(key);
        if (idx < node.numKeys && node.keys[idx] == key) {
            if (node.isLeaf) {
                // case 1: key in leaf
                for (int i = idx + 1; i < node.numKeys; i++) {
                    node.keys[i - 1] = node.keys[i];
                    node.values[i - 1] = node.values[i];
                }
                node.numKeys--;
                writeNode(node);
            } else {
                // key in internal node
                BTreeNode pred = readNode(node.children[idx]);
                if (pred.numKeys >= BTreeNode.T) {
                    // find predecessor
                    long predKey = getPredecessor(node, idx);
                    long predVal = getPredecessorValue(node, idx);
                    node.keys[idx] = predKey;
                    node.values[idx] = predVal;
                    writeNode(node);
                    deleteFromNode(node.children[idx], predKey);
                } else {
                    BTreeNode succ = readNode(node.children[idx + 1]);
                    if (succ.numKeys >= BTreeNode.T) {
                        long succKey = getSuccessor(node, idx);
                        long succVal = getSuccessorValue(node, idx);
                        node.keys[idx] = succKey;
                        node.values[idx] = succVal;
                        writeNode(node);
                        deleteFromNode(node.children[idx + 1], succKey);
                    } else {
                        // merge
                        merge(node, idx);
                        deleteFromNode(node.children[idx], key);
                    }
                }
            }
        } else {
            // key not present in this node
            if (node.isLeaf) {
                // not found
                return;
            }
            boolean flag = (idx == node.numKeys);
            BTreeNode child = readNode(node.children[idx]);
            if (child.numKeys < BTreeNode.T) {
                fill(node, idx);
                // after fill, child may have been merged; determine where to recurse
                if (flag && idx > node.numKeys) {
                    deleteFromNode(node.children[idx - 1], key);
                } else {
                    deleteFromNode(node.children[idx], key);
                }
            } else {
                deleteFromNode(node.children[idx], key);
            }
        }
    }

    private long getPredecessor(BTreeNode node, int idx) throws IOException {
        int curId = node.children[idx];
        BTreeNode cur = readNode(curId);
        while (!cur.isLeaf) {
            curId = cur.children[cur.numKeys];
            cur = readNode(curId);
        }
        return cur.keys[cur.numKeys - 1];
    }

    private long getPredecessorValue(BTreeNode node, int idx) throws IOException {
        int curId = node.children[idx];
        BTreeNode cur = readNode(curId);
        while (!cur.isLeaf) {
            curId = cur.children[cur.numKeys];
            cur = readNode(curId);
        }
        return cur.values[cur.numKeys - 1];
    }

    private long getSuccessor(BTreeNode node, int idx) throws IOException {
        int curId = node.children[idx + 1];
        BTreeNode cur = readNode(curId);
        while (!cur.isLeaf) {
            curId = cur.children[0];
            cur = readNode(curId);
        }
        return cur.keys[0];
    }

    private long getSuccessorValue(BTreeNode node, int idx) throws IOException {
        int curId = node.children[idx + 1];
        BTreeNode cur = readNode(curId);
        while (!cur.isLeaf) {
            curId = cur.children[0];
            cur = readNode(curId);
        }
        return cur.values[0];
    }

    private void fill(BTreeNode node, int idx) throws IOException {
        // ensure child exists; we will read siblings as needed below
        if (idx != 0) {
            BTreeNode left = readNode(node.children[idx - 1]);
            if (left.numKeys >= BTreeNode.T) {
                borrowFromPrev(node, idx);
                return;
            }
        }
        if (idx != node.numKeys) {
            BTreeNode right = readNode(node.children[idx + 1]);
            if (right.numKeys >= BTreeNode.T) {
                borrowFromNext(node, idx);
                return;
            }
        }
        // merge with sibling
        if (idx != node.numKeys) {
            merge(node, idx);
        } else {
            merge(node, idx - 1);
        }
    }

    private void borrowFromPrev(BTreeNode node, int idx) throws IOException {
        BTreeNode child = readNode(node.children[idx]);
        BTreeNode sibling = readNode(node.children[idx - 1]);

        // shift child's keys right
        for (int i = child.numKeys - 1; i >= 0; i--) {
            child.keys[i + 1] = child.keys[i];
            child.values[i + 1] = child.values[i];
        }
        if (!child.isLeaf) {
            for (int i = child.numKeys; i >= 0; i--) {
                child.children[i + 1] = child.children[i];
            }
        }
        // move key from parent to child
        child.keys[0] = node.keys[idx - 1];
        child.values[0] = node.values[idx - 1];

        if (!child.isLeaf) {
            child.children[0] = sibling.children[sibling.numKeys];
        }

        // move sibling's last key up to parent
        node.keys[idx - 1] = sibling.keys[sibling.numKeys - 1];
        node.values[idx - 1] = sibling.values[sibling.numKeys - 1];

        child.numKeys += 1;
        sibling.numKeys -= 1;

        writeNode(child);
        writeNode(sibling);
        writeNode(node);
    }

    private void borrowFromNext(BTreeNode node, int idx) throws IOException {
        BTreeNode child = readNode(node.children[idx]);
        BTreeNode sibling = readNode(node.children[idx + 1]);

        // move parent's key to child's last position
        child.keys[child.numKeys] = node.keys[idx];
        child.values[child.numKeys] = node.values[idx];
        if (!child.isLeaf) {
            child.children[child.numKeys + 1] = sibling.children[0];
        }

        // move sibling's first key up to parent
        node.keys[idx] = sibling.keys[0];
        node.values[idx] = sibling.values[0];

        // shift sibling's keys left
        for (int i = 1; i < sibling.numKeys; i++) {
            sibling.keys[i - 1] = sibling.keys[i];
            sibling.values[i - 1] = sibling.values[i];
        }
        if (!sibling.isLeaf) {
            for (int i = 1; i <= sibling.numKeys; i++) {
                sibling.children[i - 1] = sibling.children[i];
            }
        }

        child.numKeys += 1;
        sibling.numKeys -= 1;

        writeNode(child);
        writeNode(sibling);
        writeNode(node);
    }

    private void merge(BTreeNode node, int idx) throws IOException {
        BTreeNode child = readNode(node.children[idx]);
        BTreeNode sibling = readNode(node.children[idx + 1]);

        // move parent's key down into child
        child.keys[BTreeNode.T - 1] = node.keys[idx];
        child.values[BTreeNode.T - 1] = node.values[idx];

        // copy sibling's keys and children into child
        for (int i = 0; i < sibling.numKeys; i++) {
            child.keys[i + BTreeNode.T] = sibling.keys[i];
            child.values[i + BTreeNode.T] = sibling.values[i];
        }
        if (!child.isLeaf) {
            for (int i = 0; i <= sibling.numKeys; i++) {
                child.children[i + BTreeNode.T] = sibling.children[i];
            }
        }

        // shift keys and children in parent
        for (int i = idx + 1; i < node.numKeys; i++) {
            node.keys[i - 1] = node.keys[i];
            node.values[i - 1] = node.values[i];
        }
        for (int i = idx + 2; i <= node.numKeys; i++) {
            node.children[i - 1] = node.children[i];
        }

        child.numKeys += sibling.numKeys + 1;
        node.numKeys -= 1;

        writeNode(child);
        writeNode(node);
        // Note: sibling block remains allocated but is effectively unused now
    }

    public synchronized void close() throws IOException {
        if (raf != null) raf.close();
    }

    /**
     * Update the value for an existing key. Returns true if key found and updated.
     */
    public synchronized boolean update(long key, long value) throws IOException {
        return updateInNode(rootNodeId, key, value);
    }

    private boolean updateInNode(int nodeId, long key, long value) throws IOException {
        BTreeNode node = readNode(nodeId);
        int i = 0;
        while (i < node.numKeys && key > node.keys[i]) i++;
        if (i < node.numKeys && key == node.keys[i]) {
            node.values[i] = value;
            writeNode(node);
            return true;
        }
        if (node.isLeaf) return false;
        int childId = node.children[i];
        if (childId == 0) return false;
        return updateInNode(childId, key, value);
    }

    /**
     * Insert or update (upsert) a key->value.
     */
    public synchronized boolean upsert(long key, long value) throws IOException {
        if (search(key) != -1L) {
            return update(key, value);
        }
        return insert(key, value);
    }

    /**
     * Return the maximum key currently stored in the B-Tree, or 0 if empty.
     */
    public synchronized long getMaxKey() throws IOException {
        BTreeNode node = readNode(rootNodeId);
        // descend to rightmost leaf
        while (!node.isLeaf) {
            int childId = node.children[node.numKeys];
            if (childId == 0) break;
            node = readNode(childId);
        }
        if (node.numKeys == 0) return 0;
        return node.keys[node.numKeys - 1];
    }

    /**
     * Range search: return list of values for keys in [minKey, maxKey] inclusive.
     */
    public synchronized java.util.List<Long> rangeSearch(long minKey, long maxKey) throws IOException {
        java.util.List<Long> out = new java.util.ArrayList<>();
        rangeSearchNode(rootNodeId, minKey, maxKey, out);
        return out;
    }

    /**
     * Find the value associated with the first key >= given key. Returns -1 if none.
     */
    public synchronized long findFirstGreaterOrEqual(long key) throws IOException {
        return findFirstGEInNode(rootNodeId, key);
    }

    private long findFirstGEInNode(int nodeId, long key) throws IOException {
        BTreeNode node = readNode(nodeId);
        int i = 0;
        // find first index where keys[i] >= key
        while (i < node.numKeys && node.keys[i] < key) i++;
        if (i < node.numKeys) {
            if (node.isLeaf) {
                return node.values[i];
            } else {
                int childId = node.children[i];
                if (childId == 0) return node.values[i];
                long v = findFirstGEInNode(childId, key);
                if (v != -1L) return v;
                // if not found in child, the current key qualifies
                return node.values[i];
            }
        } else {
            // all keys in this node < key, go to rightmost child
            if (node.isLeaf) return -1L;
            int childId = node.children[i];
            if (childId == 0) return -1L;
            return findFirstGEInNode(childId, key);
        }
    }

    private void rangeSearchNode(int nodeId, long minKey, long maxKey, java.util.List<Long> out) throws IOException {
        BTreeNode node = readNode(nodeId);
        int i = 0;
        for (i = 0; i < node.numKeys; i++) {
            if (!node.isLeaf) {
                // traverse child i
                rangeSearchNode(node.children[i], minKey, maxKey, out);
            }
            long k = node.keys[i];
            if (k >= minKey && k <= maxKey) {
                out.add(node.values[i]);
            }
        }
        if (!node.isLeaf) {
            rangeSearchNode(node.children[i], minKey, maxKey, out);
        }
    }
}
