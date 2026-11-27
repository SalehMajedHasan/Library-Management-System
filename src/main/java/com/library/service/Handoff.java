package com.library.service;

/** A returned copy that was passed straight to the next member on the waitlist. */
public record Handoff(int memberId, int loanId) {
}
