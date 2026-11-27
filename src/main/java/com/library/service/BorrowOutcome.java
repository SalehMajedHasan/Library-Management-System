package com.library.service;

import java.time.LocalDate;

/** Result of a borrow request: the member either got the book or joined the waitlist. */
public record BorrowOutcome(Status status, int loanId, LocalDate dueDate, int waitlistPosition) {

    public enum Status { BORROWED, WAITLISTED }

    public static BorrowOutcome borrowed(int loanId, LocalDate dueDate) {
        return new BorrowOutcome(Status.BORROWED, loanId, dueDate, 0);
    }

    public static BorrowOutcome waitlisted(int position) {
        return new BorrowOutcome(Status.WAITLISTED, 0, null, position);
    }
}
