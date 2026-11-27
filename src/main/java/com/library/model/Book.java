package com.library.model;

/** A catalogue entry. {@code availableCopies} is the number of copies currently on the shelf. */
public record Book(int id, String isbn, String title, String author,
                   int publicationYear, int totalCopies, int availableCopies) {
}
