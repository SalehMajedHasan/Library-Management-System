package com.library.ds;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Binary search tree that maps a key to one or more values (several books can share a
 * title or an author, so each node keeps a list of values).
 *
 * <p>Complexity: put/get/remove are O(h) where h is the tree height. A tree built with
 * {@link #bulkLoad} is balanced (h ~ log2 n); a tree grown only by random inserts is
 * balanced in expectation. Worst case (sorted inserts) degenerates to O(n), which is
 * why the library index is always bulk-loaded from sorted data.
 *
 * <p>{@link #range} returns every value whose key lies in [from, to) in key order,
 * which is how prefix search ("alg" -> "alg" .. "alg\uffff") is implemented.
 */
public final class BinarySearchTree<K, V> {

    private static final class Node<K, V> {
        K key;
        List<V> values = new ArrayList<>(1);
        Node<K, V> left;
        Node<K, V> right;

        Node(K key) {
            this.key = key;
        }
    }

    private final Comparator<? super K> comparator;
    private Node<K, V> root;
    private int keyCount;
    private int valueCount;

    public BinarySearchTree(Comparator<? super K> comparator) {
        this.comparator = comparator;
    }

    /** Builds a balanced tree from the given entries (order of the input does not matter). */
    public static <K, V> BinarySearchTree<K, V> bulkLoad(Comparator<? super K> comparator,
                                                         List<Map.Entry<K, V>> entries) {
        List<Map.Entry<K, V>> sorted = new ArrayList<>(entries);
        sorted.sort(Map.Entry.comparingByKey(comparator));
        BinarySearchTree<K, V> tree = new BinarySearchTree<>(comparator);
        tree.insertBalanced(sorted, 0, sorted.size() - 1);
        return tree;
    }

    private void insertBalanced(List<Map.Entry<K, V>> sorted, int lo, int hi) {
        if (lo > hi) {
            return;
        }
        int mid = (lo + hi) >>> 1;
        put(sorted.get(mid).getKey(), sorted.get(mid).getValue());
        insertBalanced(sorted, lo, mid - 1);
        insertBalanced(sorted, mid + 1, hi);
    }

    public void put(K key, V value) {
        if (root == null) {
            root = newNode(key, value);
            return;
        }
        Node<K, V> cur = root;
        while (true) {
            int c = comparator.compare(key, cur.key);
            if (c == 0) {
                cur.values.add(value);
                valueCount++;
                return;
            }
            Node<K, V> next = c < 0 ? cur.left : cur.right;
            if (next == null) {
                Node<K, V> created = newNode(key, value);
                if (c < 0) {
                    cur.left = created;
                } else {
                    cur.right = created;
                }
                return;
            }
            cur = next;
        }
    }

    private Node<K, V> newNode(K key, V value) {
        Node<K, V> node = new Node<>(key);
        node.values.add(value);
        keyCount++;
        valueCount++;
        return node;
    }

    /** All values stored under the key (empty list if the key is absent). */
    public List<V> get(K key) {
        Node<K, V> cur = root;
        while (cur != null) {
            int c = comparator.compare(key, cur.key);
            if (c == 0) {
                return List.copyOf(cur.values);
            }
            cur = c < 0 ? cur.left : cur.right;
        }
        return List.of();
    }

    /** Removes one (key, value) pair; deletes the node when its last value is gone. */
    public boolean remove(K key, V value) {
        boolean[] removed = {false};
        root = remove(root, key, value, removed);
        return removed[0];
    }

    private Node<K, V> remove(Node<K, V> node, K key, V value, boolean[] removed) {
        if (node == null) {
            return null;
        }
        int c = comparator.compare(key, node.key);
        if (c < 0) {
            node.left = remove(node.left, key, value, removed);
            return node;
        }
        if (c > 0) {
            node.right = remove(node.right, key, value, removed);
            return node;
        }
        if (!node.values.remove(value)) {
            return node;
        }
        removed[0] = true;
        valueCount--;
        if (!node.values.isEmpty()) {
            return node;
        }
        keyCount--;
        if (node.left == null) {
            return node.right;
        }
        if (node.right == null) {
            return node.left;
        }
        // two children: replace this node's content with its in-order successor
        Node<K, V> successor = node.right;
        while (successor.left != null) {
            successor = successor.left;
        }
        node.key = successor.key;
        node.values = successor.values;
        node.right = removeMin(node.right);
        return node;
    }

    private Node<K, V> removeMin(Node<K, V> node) {
        if (node.left == null) {
            return node.right;
        }
        node.left = removeMin(node.left);
        return node;
    }

    /** Values whose key k satisfies {@code fromInclusive <= k < toExclusive}, in key order. */
    public List<V> range(K fromInclusive, K toExclusive) {
        List<V> out = new ArrayList<>();
        range(root, fromInclusive, toExclusive, out);
        return out;
    }

    private void range(Node<K, V> node, K from, K to, List<V> out) {
        if (node == null) {
            return;
        }
        int cFrom = comparator.compare(from, node.key);
        int cTo = comparator.compare(node.key, to);
        if (cFrom < 0) {
            range(node.left, from, to, out);
        }
        if (cFrom <= 0 && cTo < 0) {
            out.addAll(node.values);
        }
        if (cTo < 0) {
            range(node.right, from, to, out);
        }
    }

    /** All values in ascending key order. */
    public List<V> inOrder() {
        List<V> out = new ArrayList<>(valueCount);
        inOrder(root, out);
        return out;
    }

    private void inOrder(Node<K, V> node, List<V> out) {
        if (node == null) {
            return;
        }
        inOrder(node.left, out);
        out.addAll(node.values);
        inOrder(node.right, out);
    }

    /** Number of levels (0 for an empty tree, 1 for a single node). */
    public int height() {
        return height(root);
    }

    private int height(Node<K, V> node) {
        return node == null ? 0 : 1 + Math.max(height(node.left), height(node.right));
    }

    public int keyCount() {
        return keyCount;
    }

    public int size() {
        return valueCount;
    }

    public boolean isEmpty() {
        return valueCount == 0;
    }
}
