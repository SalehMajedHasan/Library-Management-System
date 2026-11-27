package com.library.service;

import com.library.ds.BinarySearchTree;
import com.library.model.Book;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * In-memory search index made of three binary search trees (title, author, ISBN).
 * The trees store only book ids; the details are loaded from the database, so the index
 * never serves stale copy counts. Keys are normalised (lower-case, ISBN without hyphens).
 */
public final class BookIndex {

    private BinarySearchTree<String, Integer> byTitle = newTree();
    private BinarySearchTree<String, Integer> byAuthor = newTree();
    private BinarySearchTree<String, Integer> byIsbn = newTree();

    private static BinarySearchTree<String, Integer> newTree() {
        return new BinarySearchTree<>(Comparator.<String>naturalOrder());
    }

    public static String normalizeText(String text) {
        return text.trim().toLowerCase(Locale.ROOT);
    }

    public static String normalizeIsbn(String isbn) {
        return isbn.replaceAll("[\\s-]", "").toUpperCase(Locale.ROOT);
    }

    /** Rebuilds all three trees as balanced trees (O(n log n)). */
    public void rebuild(Collection<Book> books) {
        List<Map.Entry<String, Integer>> titles = new ArrayList<>(books.size());
        List<Map.Entry<String, Integer>> authors = new ArrayList<>(books.size());
        List<Map.Entry<String, Integer>> isbns = new ArrayList<>(books.size());
        for (Book b : books) {
            titles.add(Map.entry(normalizeText(b.title()), b.id()));
            authors.add(Map.entry(normalizeText(b.author()), b.id()));
            isbns.add(Map.entry(normalizeIsbn(b.isbn()), b.id()));
        }
        Comparator<String> natural = Comparator.naturalOrder();
        byTitle = BinarySearchTree.bulkLoad(natural, titles);
        byAuthor = BinarySearchTree.bulkLoad(natural, authors);
        byIsbn = BinarySearchTree.bulkLoad(natural, isbns);
    }

    public void add(Book b) {
        byTitle.put(normalizeText(b.title()), b.id());
        byAuthor.put(normalizeText(b.author()), b.id());
        byIsbn.put(normalizeIsbn(b.isbn()), b.id());
    }

    public void remove(Book b) {
        byTitle.remove(normalizeText(b.title()), b.id());
        byAuthor.remove(normalizeText(b.author()), b.id());
        byIsbn.remove(normalizeIsbn(b.isbn()), b.id());
    }

    public List<Integer> findByIsbn(String isbn) {
        return byIsbn.get(normalizeIsbn(isbn));
    }

    public List<Integer> searchTitlePrefix(String prefix) {
        return prefixSearch(byTitle, normalizeText(prefix));
    }

    public List<Integer> searchAuthorPrefix(String prefix) {
        return prefixSearch(byAuthor, normalizeText(prefix));
    }

    private static List<Integer> prefixSearch(BinarySearchTree<String, Integer> tree, String prefix) {
        return tree.range(prefix, prefix + Character.MAX_VALUE);
    }

    public int titleTreeHeight() {
        return byTitle.height();
    }

    public int size() {
        return byIsbn.size();
    }
}
