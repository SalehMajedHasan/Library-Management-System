package com.library;

import com.library.ds.LinkedQueue;
import com.library.ds.LinkedStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.NoSuchElementException;

import static org.junit.jupiter.api.Assertions.*;

class StackAndQueueTest {

    @Test
    void stackIsLifo() {
        LinkedStack<Integer> s = new LinkedStack<>();
        s.push(1);
        s.push(2);
        s.push(3);
        assertEquals(3, s.peek());
        assertEquals(3, s.pop());
        assertEquals(2, s.pop());
        assertEquals(1, s.size());
        assertEquals(1, s.pop());
        assertTrue(s.isEmpty());
    }

    @Test
    void emptyStackThrows() {
        LinkedStack<Integer> s = new LinkedStack<>();
        assertThrows(NoSuchElementException.class, s::pop);
        assertThrows(NoSuchElementException.class, s::peek);
    }

    @Test
    void queueIsFifo() {
        LinkedQueue<String> q = new LinkedQueue<>();
        q.enqueue("a");
        q.enqueue("b");
        q.enqueue("c");
        assertEquals("a", q.peek());
        assertEquals("a", q.dequeue());
        assertEquals("b", q.dequeue());
        q.enqueue("d");
        assertEquals(List.of("c", "d"), q.toList());
        assertEquals("c", q.dequeue());
        assertEquals("d", q.dequeue());
        assertTrue(q.isEmpty());
    }

    @Test
    void emptyQueueThrowsAndCanBeReused() {
        LinkedQueue<String> q = new LinkedQueue<>();
        assertThrows(NoSuchElementException.class, q::dequeue);
        assertThrows(NoSuchElementException.class, q::peek);
        q.enqueue("x");
        q.dequeue();
        q.enqueue("y");                       // tail must have been reset correctly
        assertEquals(List.of("y"), q.toList());
    }

    @Test
    void removeIfHandlesHeadMiddleAndTail() {
        LinkedQueue<Integer> q = new LinkedQueue<>();
        for (int i = 1; i <= 6; i++) {
            q.enqueue(i);
        }
        assertTrue(q.removeIf(x -> x == 1 || x == 3 || x == 6));
        assertEquals(List.of(2, 4, 5), q.toList());
        q.enqueue(7);                         // tail pointer must still be valid
        assertEquals(List.of(2, 4, 5, 7), q.toList());
        assertFalse(q.removeIf(x -> x == 99));
        assertEquals(4, q.size());
    }
}
