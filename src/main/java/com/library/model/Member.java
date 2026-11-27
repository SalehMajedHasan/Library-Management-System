package com.library.model;

import java.time.LocalDate;

/** A library member. {@code maxLoans} limits how many books the member may hold at once. */
public record Member(int id, String name, String email, LocalDate joinedAt, int maxLoans) {
}
