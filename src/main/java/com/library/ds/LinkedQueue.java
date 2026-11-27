package com.library.ds;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import java.util.function.Predicate;

/**
 * FIFO queue backed by a singly linked list with head and tail pointers.
 * enqueue/dequeue/peek are O(1). Used for the per-book waitlist: the member who
 * has waited longest receives the next returned copy.
 */
public final class LinkedQueue<T> {

    private static final class Node<T> {
        final T value;
        Node<T> next;

        Node(T value) {
            this.value = value;
        }
    }

    private Node<T> head;
    private Node<T> tail;
    private int size;

    public void enqueue(T value) {
        Node<T> node = new Node<>(value);
        if (tail == null) {
            head = node;
        } else {
            tail.next = node;
        }
        tail = node;
        size++;
    }

    public T dequeue() {
        if (head == null) {
            throw new NoSuchElementException("queue is empty");
        }
        T value = head.value;
        head = head.next;
        if (head == null) {
            tail = null;
        }
        size--;
        return value;
    }

    public T peek() {
        if (head == null) {
            throw new NoSuchElementException("queue is empty");
        }
        return head.value;
    }

    /** Removes every element matching the filter (O(n)); returns true if anything was removed. */
    public boolean removeIf(Predicate<? super T> filter) {
        boolean removed = false;
        Node<T> prev = null;
        Node<T> cur = head;
        while (cur != null) {
            if (filter.test(cur.value)) {
                removed = true;
                size--;
                if (prev == null) {
                    head = cur.next;
                } else {
                    prev.next = cur.next;
                }
                if (cur == tail) {
                    tail = prev;
                }
            } else {
                prev = cur;
            }
            cur = cur.next;
        }
        return removed;
    }

    /** Snapshot of the queue in FIFO order (the queue itself is not modified). */
    public List<T> toList() {
        List<T> out = new ArrayList<>(size);
        for (Node<T> n = head; n != null; n = n.next) {
            out.add(n.value);
        }
        return out;
    }

    public boolean isEmpty() {
        return size == 0;
    }

    public int size() {
        return size;
    }
}
