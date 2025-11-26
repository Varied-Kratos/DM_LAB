package db;

import btree.BTree;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.ArrayList;
import java.util.List;

/**
 * SecondaryIndex maps longKey -> linked-list head (file offset) stored in a list file.
 * The BTree stores (long key) -> (long headOffset). The list file stores nodes: [long next, long dataOffset]
 * Each node is 16 bytes. headOffset == -1 means empty.
 */
public class SecondaryIndex {
    private final BTree btree;
    private final RandomAccessFile listRaf;
    private final File listFile;

    public SecondaryIndex(File indexFile, File listFile, boolean createNew) throws IOException {
        this.btree = new BTree(indexFile, createNew);
        this.listFile = listFile;
        this.listRaf = new RandomAccessFile(listFile, "rw");
        if (createNew) {
            // truncate list file
            this.listRaf.setLength(0);
        }
    }

    public void close() throws IOException {
        if (btree != null) btree.close();
        if (listRaf != null) listRaf.close();
    }

    /**
     * Add mapping key -> dataOffset. Allows multiple offsets per key.
     */
    public synchronized void add(long key, long dataOffset) throws IOException {
        long head = btree.search(key);
        if (head == -1L) head = -1L;
        // append new node: [next (8), dataOffset (8)]
        long nodePos = listRaf.length();
        listRaf.seek(nodePos);
        listRaf.writeLong(head);
        listRaf.writeLong(dataOffset);
        // update btree: set head -> nodePos
        if (head == -1L) {
            btree.insert(key, nodePos);
        } else {
            btree.update(key, nodePos);
        }
    }

    /**
     * Get all dataOffsets for key. Returns empty list if not present.
     */
    public synchronized List<Long> get(long key) throws IOException {
        List<Long> out = new ArrayList<>();
        long head = btree.search(key);
        if (head == -1L) return out;
        long cur = head;
        while (cur >= 0 && cur + 16 <= listRaf.length()) {
            listRaf.seek(cur);
            long next = listRaf.readLong();
            long dataOffset = listRaf.readLong();
            out.add(dataOffset);
            if (next == -1L) break;
            cur = next;
        }
        return out;
    }

    /**
     * Range get: for keys in [minKey, maxKey] return all data offsets aggregated.
     */
    public synchronized List<Long> rangeGet(long minKey, long maxKey) throws IOException {
        List<Long> out = new ArrayList<>();
        java.util.List<Long> heads = btree.rangeSearch(minKey, maxKey);
        for (Long head : heads) {
            long cur = head;
            while (cur >= 0 && cur + 16 <= listRaf.length()) {
                listRaf.seek(cur);
                long next = listRaf.readLong();
                long dataOffset = listRaf.readLong();
                out.add(dataOffset);
                if (next == -1L) break;
                cur = next;
            }
        }
        return out;
    }

    /**
     * Find head value for first key >= given key. Returns -1 if none.
     */
    public synchronized long findFirstGreaterOrEqual(long key) throws IOException {
        return btree.findFirstGreaterOrEqual(key);
    }

    /**
     * Remove a single mapping key -> dataOffset. If resulting list empty, remove key from btree.
     */
    public synchronized boolean remove(long key, long dataOffset) throws IOException {
        List<Long> curList = get(key);
        if (curList.isEmpty()) return false;
        boolean removed = false;
        List<Long> filtered = new ArrayList<>();
        for (Long v : curList) {
            if (!removed && v == dataOffset) { removed = true; continue; }
            filtered.add(v);
        }
        if (!removed) return false;
        // rebuild linked list and update btree
        if (filtered.isEmpty()) {
            btree.delete(key);
            return true;
        }
        long head = -1L;
        // append nodes for filtered values so that order preserved (we will push in reverse)
        for (int i = filtered.size() -1; i >= 0; i--) {
            long v = filtered.get(i);
            long nodePos = listRaf.length();
            listRaf.seek(nodePos);
            listRaf.writeLong(head);
            listRaf.writeLong(v);
            head = nodePos;
        }
        btree.update(key, head);
        return true;
    }

    /**
     * Remove the key entirely.
     */
    public synchronized boolean deleteKey(long key) throws IOException {
        return btree.delete(key);
    }
}
