package com.library.model;

import java.time.LocalDate;

/** One borrowing transaction. {@code returnedAt == null} means the loan is still active. */
public record Loan(int id, int bookId, int memberId, LocalDate borrowedAt,
                   LocalDate dueDate, LocalDate returnedAt, int fineCents) {
    public boolean isActive() {
        return returnedAt == null;
    }
}
