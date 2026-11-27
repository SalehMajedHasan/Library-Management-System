package com.library;

import com.library.db.Database;
import com.library.model.Book;
import com.library.model.Loan;
import com.library.model.Member;
import com.library.service.BorrowOutcome;
import com.library.service.LibraryException;
import com.library.service.LibraryService;
import com.library.service.ReturnOutcome;
import com.library.util.AdjustableClock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class LibraryServiceTest {

    private Database db;
    private AdjustableClock clock;
    private LibraryService svc;

    @BeforeEach
    void setUp() {
        db = Database.inMemory();
        clock = new AdjustableClock(LocalDate.of(2026, 11, 27));
        svc = new LibraryService(db, clock);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    private Book book(String isbn, String title, int copies) {
        return svc.addBook(isbn, title, "Some Author", 2020, copies);
    }

    private Member member(String name) {
        return svc.addMember(name, name.toLowerCase() + "@example.com", 3);
    }

    private int availableCopies(Book b) {
        return svc.getBook(b.id()).orElseThrow().availableCopies();
    }

    // ------------------------------------------------------------ borrowing

    @Test
    void borrowTakesACopyAndCreatesALoanDueInTwoWeeks() {
        Book b = book("9780000000001", "Alpha", 2);
        Member m = member("Ann");
        BorrowOutcome out = svc.borrow(m.id(), b.id());
        assertEquals(BorrowOutcome.Status.BORROWED, out.status());
        assertEquals(LocalDate.of(2026, 12, 11), out.dueDate());
        assertEquals(1, availableCopies(b));
        assertEquals(1, svc.activeLoansOf(m.id()).size());
    }

    @Test
    void borrowingWhenNoCopyIsFreeJoinsTheWaitlistInOrder() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        Member cy = member("Cy");
        svc.borrow(a.id(), b.id());
        BorrowOutcome o1 = svc.borrow(bob.id(), b.id());
        BorrowOutcome o2 = svc.borrow(cy.id(), b.id());
        assertEquals(BorrowOutcome.Status.WAITLISTED, o1.status());
        assertEquals(1, o1.waitlistPosition());
        assertEquals(2, o2.waitlistPosition());
        assertEquals(List.of(bob.id(), cy.id()), svc.waitlistOf(b.id()));
        assertEquals(0, availableCopies(b));
    }

    @Test
    void returningHandsTheCopyToTheFirstWaitingMember() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        Member cy = member("Cy");
        int loanId = svc.borrow(a.id(), b.id()).loanId();
        svc.borrow(bob.id(), b.id());
        svc.borrow(cy.id(), b.id());

        ReturnOutcome r = svc.returnBook(loanId);

        assertEquals(1, r.handoffs().size());
        assertEquals(bob.id(), r.handoffs().get(0).memberId());
        assertEquals(List.of(cy.id()), svc.waitlistOf(b.id()));
        assertEquals(0, availableCopies(b));
        assertEquals(1, svc.activeLoansOf(bob.id()).size());
    }

    @Test
    void waitlistSurvivesARestartBecauseItIsPersisted() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        svc.borrow(a.id(), b.id());
        svc.borrow(bob.id(), b.id());
        LibraryService restarted = new LibraryService(db, clock);
        assertEquals(List.of(bob.id()), restarted.waitlistOf(b.id()));
        assertTrue(restarted.findByIsbn("9780000000001").isPresent());
    }

    @Test
    void rejectsDuplicateLoanLimitUnknownIdsAndDoubleWaitlisting() {
        Book b1 = book("9780000000001", "One", 5);
        Book b2 = book("9780000000002", "Two", 5);
        Book b3 = book("9780000000003", "Three", 5);
        Book b4 = book("9780000000004", "Four", 5);
        Book single = book("9780000000005", "Single", 1);
        Member m = member("Ann");
        Member other = member("Bob");

        svc.borrow(m.id(), b1.id());
        assertThrows(LibraryException.class, () -> svc.borrow(m.id(), b1.id()));          // same book twice
        svc.borrow(m.id(), b2.id());
        svc.borrow(m.id(), b3.id());
        assertThrows(LibraryException.class, () -> svc.borrow(m.id(), b4.id()));          // limit of 3
        assertThrows(LibraryException.class, () -> svc.borrow(999, b1.id()));             // unknown member
        assertThrows(LibraryException.class, () -> svc.borrow(other.id(), 999));          // unknown book

        svc.borrow(other.id(), single.id());
        Member third = member("Cy");
        svc.borrow(third.id(), single.id());                                              // waitlisted
        assertThrows(LibraryException.class, () -> svc.borrow(third.id(), single.id())); // twice on waitlist
    }

    @Test
    void failedBorrowChangesNothing() {
        Book b = book("9780000000001", "Alpha", 2);
        assertThrows(LibraryException.class, () -> svc.borrow(999, b.id()));
        assertEquals(2, availableCopies(b));
        assertEquals(0, svc.undoHistorySize());
    }

    // ------------------------------------------------------------ returning

    @Test
    void lateReturnCostsTwentyFiveCentsPerDay() {
        Book b = book("9780000000001", "Alpha", 1);
        Member m = member("Ann");
        int loanId = svc.borrow(m.id(), b.id()).loanId();
        clock.advanceDays(14 + 6);                       // 6 days after the due date
        ReturnOutcome r = svc.returnBook(loanId);
        assertEquals(6, r.daysOverdue());
        assertEquals(150, r.fineCents());
        assertEquals(1, availableCopies(b));
    }

    @Test
    void returnOnTheDueDateIsFree() {
        Book b = book("9780000000001", "Alpha", 1);
        Member m = member("Ann");
        int loanId = svc.borrow(m.id(), b.id()).loanId();
        clock.advanceDays(14);
        assertEquals(0, svc.returnBook(loanId).fineCents());
    }

    @Test
    void cannotReturnTwiceOrReturnUnknownLoan() {
        Book b = book("9780000000001", "Alpha", 1);
        Member m = member("Ann");
        int loanId = svc.borrow(m.id(), b.id()).loanId();
        svc.returnBook(loanId);
        assertThrows(LibraryException.class, () -> svc.returnBook(loanId));
        assertThrows(LibraryException.class, () -> svc.returnBook(12345));
        assertEquals(1, availableCopies(b));              // not incremented twice
    }

    @Test
    void waiterWhoReachedTheirLimitIsSkippedAndTheNextOneGetsTheCopy() {
        Book contested = book("9780000000001", "Contested", 1);
        Book f1 = book("9780000000002", "Filler1", 3);
        Member holder = member("Ann");
        Member busy = svc.addMember("Busy", "busy@example.com", 1);
        Member patient = member("Pat");
        int loanId = svc.borrow(holder.id(), contested.id()).loanId();
        svc.borrow(busy.id(), contested.id());           // waitlisted (limit not reached yet)
        svc.borrow(patient.id(), contested.id());        // waitlisted
        svc.borrow(busy.id(), f1.id());                  // busy now holds 1 of 1 allowed

        ReturnOutcome r = svc.returnBook(loanId);

        assertEquals(1, r.handoffs().size());
        assertEquals(patient.id(), r.handoffs().get(0).memberId());
        assertTrue(svc.waitlistOf(contested.id()).isEmpty());
    }

    // ----------------------------------------------------------------- undo

    @Test
    void undoIsLastInFirstOut() {
        Book b = book("9780000000001", "Alpha", 3);
        Member m = member("Ann");
        int first = svc.borrow(m.id(), b.id()).loanId();
        Member n = member("Bob");
        svc.borrow(n.id(), b.id());
        assertEquals(2, svc.undoHistorySize());

        svc.undoLast();                                   // undoes Bob's borrow, not Ann's
        assertEquals(0, svc.activeLoansOf(n.id()).size());
        assertEquals(1, svc.activeLoansOf(m.id()).size());
        assertEquals(2, availableCopies(b));
        assertEquals(first, svc.activeLoansOf(m.id()).get(0).id());
    }

    @Test
    void undoReturnReopensTheLoan() {
        Book b = book("9780000000001", "Alpha", 1);
        Member m = member("Ann");
        int loanId = svc.borrow(m.id(), b.id()).loanId();
        svc.returnBook(loanId);
        svc.undoLast();
        assertEquals(0, availableCopies(b));
        List<Loan> active = svc.activeLoansOf(m.id());
        assertEquals(1, active.size());
        assertEquals(loanId, active.get(0).id());
    }

    @Test
    void undoReturnIsRefusedOnceTheCopyWentToAWaitingMember() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        int loanId = svc.borrow(a.id(), b.id()).loanId();
        svc.borrow(bob.id(), b.id());
        svc.returnBook(loanId);
        assertThrows(LibraryException.class, () -> svc.undoLast());
        assertEquals(1, svc.activeLoansOf(bob.id()).size());
        assertEquals(0, availableCopies(b));
    }

    @Test
    void undoBorrowPassesTheFreedCopyToTheWaitlist() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        svc.borrow(a.id(), b.id());
        svc.borrow(bob.id(), b.id());                     // waitlisted
        svc.undoLast();                                   // Ann's borrow cancelled
        assertEquals(1, svc.activeLoansOf(bob.id()).size());
        assertTrue(svc.waitlistOf(b.id()).isEmpty());
    }

    @Test
    void undoWithEmptyHistoryFails() {
        assertThrows(LibraryException.class, () -> svc.undoLast());
    }

    // ------------------------------------------------------- books & members

    @Test
    void addBookValidatesInput() {
        assertThrows(LibraryException.class, () -> svc.addBook("123", "T", "A", 2000, 1));        // bad ISBN
        assertThrows(LibraryException.class, () -> svc.addBook("9780000000001", " ", "A", 2000, 1));
        assertThrows(LibraryException.class, () -> svc.addBook("9780000000001", "T", "", 2000, 1));
        assertThrows(LibraryException.class, () -> svc.addBook("9780000000001", "T", "A", 1000, 1));
        assertThrows(LibraryException.class, () -> svc.addBook("9780000000001", "T", "A", 2000, 0));
        assertEquals(0, svc.listBooks().size());
    }

    @Test
    void duplicateIsbnIsRejectedEvenWithHyphens() {
        book("9780000000001", "Alpha", 1);
        assertThrows(LibraryException.class, () -> svc.addBook("978-0-00-000000-1", "Other", "A", 2000, 1));
    }

    @Test
    void addMemberValidatesAndRejectsDuplicateEmail() {
        assertThrows(LibraryException.class, () -> svc.addMember("", "a@b.com", 3));
        assertThrows(LibraryException.class, () -> svc.addMember("Ann", "not-an-email", 3));
        assertThrows(LibraryException.class, () -> svc.addMember("Ann", "a@b.com", 0));
        svc.addMember("Ann", "a@b.com", 3);
        assertThrows(LibraryException.class, () -> svc.addMember("Other", "A@B.com", 3));
    }

    @Test
    void updateBookKeepsIndexAndCopyCountsConsistent() {
        Book b = book("9780000000001", "Alpha", 3);
        Member m = member("Ann");
        svc.borrow(m.id(), b.id());                       // 2 left
        Book updated = svc.updateBook(b.id(), "9780000000001", "Beta", "New Author", 2021, 5);
        assertEquals(5, updated.totalCopies());
        assertEquals(4, updated.availableCopies());
        assertTrue(svc.searchTitlePrefix("alpha").isEmpty());
        assertEquals(1, svc.searchTitlePrefix("beta").size());
        assertEquals(1, svc.searchAuthorPrefix("new").size());
        assertThrows(LibraryException.class,
                () -> svc.updateBook(b.id(), "9780000000001", "Beta", "A", 2021, 0));  // below loans
    }

    @Test
    void increasingCopiesServesTheWaitlist() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        svc.borrow(a.id(), b.id());
        svc.borrow(bob.id(), b.id());                     // waitlisted
        svc.updateBook(b.id(), "9780000000001", "Alpha", "Some Author", 2020, 2);
        assertEquals(1, svc.activeLoansOf(bob.id()).size());
        assertTrue(svc.waitlistOf(b.id()).isEmpty());
    }

    @Test
    void deleteIsBlockedByLoanHistoryButAllowedOtherwise() {
        Book used = book("9780000000001", "Used", 1);
        Book unused = book("9780000000002", "Unused", 1);
        Member m = member("Ann");
        Member idle = member("Idle");
        svc.returnBook(svc.borrow(m.id(), used.id()).loanId());

        assertThrows(LibraryException.class, () -> svc.deleteBook(used.id()));
        assertThrows(LibraryException.class, () -> svc.deleteMember(m.id()));
        svc.deleteBook(unused.id());
        svc.deleteMember(idle.id());
        assertTrue(svc.findByIsbn("9780000000002").isEmpty());
        assertTrue(svc.getMember(idle.id()).isEmpty());
        assertThrows(LibraryException.class, () -> svc.deleteBook(unused.id()));
    }

    @Test
    void deletingAWaitingMemberRemovesThemFromTheQueue() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        svc.borrow(a.id(), b.id());
        svc.borrow(bob.id(), b.id());
        svc.deleteMember(bob.id());
        assertTrue(svc.waitlistOf(b.id()).isEmpty());
    }

    @Test
    void cancelReservationRemovesTheMemberFromTheQueue() {
        Book b = book("9780000000001", "Alpha", 1);
        Member a = member("Ann");
        Member bob = member("Bob");
        svc.borrow(a.id(), b.id());
        svc.borrow(bob.id(), b.id());
        svc.cancelReservation(bob.id(), b.id());
        assertTrue(svc.waitlistOf(b.id()).isEmpty());
        assertThrows(LibraryException.class, () -> svc.cancelReservation(bob.id(), b.id()));
    }

    // --------------------------------------------------------------- search

    @Test
    void searchesByIsbnTitleAuthorAndSubstring() {
        svc.addBook("978-0-262-03384-8", "Introduction to Algorithms", "Thomas Cormen", 2009, 1);
        svc.addBook("9780321573513", "Algorithms", "Robert Sedgewick", 2011, 1);
        svc.addBook("9780132350884", "Clean Code", "Robert Martin", 2008, 1);

        assertEquals("Clean Code", svc.findByIsbn("9780132350884").orElseThrow().title());
        assertEquals("Introduction to Algorithms", svc.findByIsbn("9780262033848").orElseThrow().title());
        assertTrue(svc.findByIsbn("9999999999999").isEmpty());
        assertEquals(1, svc.searchTitlePrefix("alg").size());
        assertEquals(2, svc.searchAuthorPrefix("robert").size());
        assertEquals(2, svc.searchTitleContains("ALGORITHMS").size());
        assertTrue(svc.searchTitleContains("100%").isEmpty());     // wildcard characters are escaped
    }

    @Test
    void searchTreeStaysBalancedAfterReload() {
        for (int i = 0; i < 300; i++) {
            svc.addBook(String.format("9781%09d", i), String.format("Title %05d", i), "Author", 2000, 1);
        }
        svc.reloadMemoryState();
        assertTrue(svc.titleTreeHeight() <= 10, "height " + svc.titleTreeHeight());   // log2(300) ~ 8.2
    }

    @Test
    void overdueReportListsOnlyActiveLateLoans() {
        Book b1 = book("9780000000001", "Alpha", 1);
        Book b2 = book("9780000000002", "Beta", 1);
        Member m = member("Ann");
        int late = svc.borrow(m.id(), b1.id()).loanId();
        clock.advanceDays(10);
        svc.borrow(m.id(), b2.id());
        clock.advanceDays(10);                            // first loan is 6 days late, second is not
        List<Loan> overdue = svc.overdueLoans();
        assertEquals(1, overdue.size());
        assertEquals(late, overdue.get(0).id());
    }
}
