package com.library;

import com.library.model.Book;
import com.library.service.BookIndex;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class BookIndexTest {

    private static Book book(int id, String isbn, String title, String author) {
        return new Book(id, isbn, title, author, 2020, 1, 1);
    }

    private static BookIndex sample() {
        BookIndex index = new BookIndex();
        index.rebuild(List.of(
                book(1, "9780262033848", "Introduction to Algorithms", "Thomas H. Cormen"),
                book(2, "9780321573513", "Algorithms", "Robert Sedgewick"),
                book(3, "9780132350884", "Clean Code", "Robert C. Martin"),
                book(4, "9780134685991", "Effective Java", "Joshua Bloch")));
        return index;
    }

    @Test
    void findsByIsbnIgnoringHyphensAndCase() {
        BookIndex index = sample();
        assertEquals(List.of(3), index.findByIsbn("978-0-13-235088-4"));
        assertTrue(index.findByIsbn("0000000000000").isEmpty());
    }

    @Test
    void titlePrefixIsCaseInsensitiveAndOrdered() {
        BookIndex index = sample();
        assertEquals(List.of(2), index.searchTitlePrefix("ALG"));
        assertEquals(List.of(2, 3, 4, 1), index.searchTitlePrefix(""));   // whole catalogue, in title order
        assertTrue(index.searchTitlePrefix("zzz").isEmpty());
    }

    @Test
    void authorPrefixFindsSeveralBooks() {
        BookIndex index = sample();
        assertEquals(List.of(3, 2), index.searchAuthorPrefix("robert"));
    }

    @Test
    void addAndRemoveKeepTheTreesInSync() {
        BookIndex index = sample();
        Book extra = book(5, "9781118771334", "Algorithms Unlocked", "Cormen");
        index.add(extra);
        assertEquals(List.of(2, 5), index.searchTitlePrefix("algorithms"));
        index.remove(extra);
        assertEquals(List.of(2), index.searchTitlePrefix("algorithms"));
        assertTrue(index.findByIsbn("9781118771334").isEmpty());
    }
}
