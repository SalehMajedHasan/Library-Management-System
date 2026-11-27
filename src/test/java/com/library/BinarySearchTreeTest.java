package com.library;

import com.library.ds.BinarySearchTree;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class BinarySearchTreeTest {

    private static BinarySearchTree<Integer, String> tree() {
        return new BinarySearchTree<>(Comparator.<Integer>naturalOrder());
    }

    @Test
    void emptyTreeBehaves() {
        BinarySearchTree<Integer, String> t = tree();
        assertTrue(t.isEmpty());
        assertEquals(0, t.height());
        assertTrue(t.get(1).isEmpty());
        assertTrue(t.inOrder().isEmpty());
        assertTrue(t.range(0, 10).isEmpty());
        assertFalse(t.remove(1, "x"));
    }

    @Test
    void putAndGetIncludingDuplicateKeys() {
        BinarySearchTree<Integer, String> t = tree();
        t.put(5, "a");
        t.put(3, "b");
        t.put(5, "c");
        assertEquals(List.of("a", "c"), t.get(5));
        assertEquals(List.of("b"), t.get(3));
        assertEquals(2, t.keyCount());
        assertEquals(3, t.size());
    }

    @Test
    void inOrderIsSorted() {
        BinarySearchTree<Integer, String> t = tree();
        for (int k : new int[]{50, 30, 70, 20, 40, 60, 80}) {
            t.put(k, "v" + k);
        }
        assertEquals(List.of("v20", "v30", "v40", "v50", "v60", "v70", "v80"), t.inOrder());
    }

    @Test
    void removeLeafOneChildAndTwoChildren() {
        BinarySearchTree<Integer, String> t = tree();
        for (int k : new int[]{50, 30, 70, 20, 40, 60, 80, 65}) {
            t.put(k, "v" + k);
        }
        assertTrue(t.remove(20, "v20"));          // leaf
        assertTrue(t.remove(60, "v60"));          // one child (65)
        assertTrue(t.remove(50, "v50"));          // two children (root)
        assertEquals(List.of("v30", "v40", "v65", "v70", "v80"), t.inOrder());
        assertEquals(5, t.size());
    }

    @Test
    void removingOneOfSeveralValuesKeepsTheNode() {
        BinarySearchTree<Integer, String> t = tree();
        t.put(1, "a");
        t.put(1, "b");
        assertTrue(t.remove(1, "a"));
        assertEquals(List.of("b"), t.get(1));
        assertFalse(t.remove(1, "zzz"));
        assertTrue(t.remove(1, "b"));
        assertTrue(t.get(1).isEmpty());
        assertEquals(0, t.keyCount());
    }

    @Test
    void rangeIsInclusiveExclusiveAndOrdered() {
        BinarySearchTree<Integer, String> t = tree();
        for (int k = 1; k <= 10; k++) {
            t.put(k, "v" + k);
        }
        assertEquals(List.of("v3", "v4", "v5"), t.range(3, 6));
        assertTrue(t.range(11, 20).isEmpty());
    }

    @Test
    void bulkLoadProducesABalancedTreeEvenForSortedInput() {
        List<Map.Entry<Integer, String>> entries = new ArrayList<>();
        for (int i = 0; i < 10_000; i++) {
            entries.add(Map.entry(i, "v" + i));       // already sorted: worst case for naive inserts
        }
        BinarySearchTree<Integer, String> t = BinarySearchTree.bulkLoad(Comparator.<Integer>naturalOrder(), entries);
        assertEquals(10_000, t.size());
        assertTrue(t.height() <= 14, "height was " + t.height());   // log2(10000) ~ 13.3
        assertEquals(List.of("v1234"), t.get(1234));
    }

    @Test
    void naiveSortedInsertsDegenerateIntoALinkedList() {
        BinarySearchTree<Integer, String> t = tree();
        for (int i = 0; i < 500; i++) {
            t.put(i, "v");
        }
        assertEquals(500, t.height());
    }
}
