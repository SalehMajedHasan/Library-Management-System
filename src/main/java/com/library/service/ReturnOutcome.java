package com.library.service;

import java.util.List;

/** Result of returning a book: fine owed (in cents) and any waitlist hand-offs it triggered. */
public record ReturnOutcome(int loanId, int fineCents, long daysOverdue, List<Handoff> handoffs) {
}
