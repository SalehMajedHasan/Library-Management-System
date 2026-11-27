package com.library.model;

/** One waitlist entry (member waiting for a copy of a book). */
public record Reservation(int bookId, int memberId) {
}
