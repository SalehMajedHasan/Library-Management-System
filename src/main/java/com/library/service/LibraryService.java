package com.library.service;

import com.library.db.BookDao;
import com.library.db.Database;
import com.library.db.LoanDao;
import com.library.db.MemberDao;
import com.library.db.ReservationDao;
import com.library.ds.LinkedQueue;
import com.library.ds.LinkedStack;
import com.library.model.Book;
import com.library.model.Loan;
import com.library.model.Member;
import com.library.model.Reservation;

import java.sql.SQLException;
import java.time.Clock;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * Business logic of the library. It combines
 * <ul>
 *   <li>the SQL database (source of truth, ACID transactions),</li>
 *   <li>a {@link BookIndex} of binary search trees for fast search,</li>
 *   <li>a FIFO {@link LinkedQueue} per book for the waitlist, and</li>
 *   <li>a {@link LinkedStack} of actions for "undo last borrow/return".</li>
 * </ul>
 * Database changes happen inside a transaction first; the in-memory structures are updated
 * only after the commit succeeds, so a rollback can never leave them out of sync.
 */
public final class LibraryService {

    public static final int LOAN_DAYS = 14;
    public static final int FINE_PER_DAY_CENTS = 25;

    private static final Pattern ISBN = Pattern.compile("\\d{9}[\\dX]|\\d{13}");
    private static final Pattern EMAIL = Pattern.compile("[^@\\s]+@[^@\\s]+\\.[^@\\s]+");

    private enum ActionType { BORROW, RETURN }

    private record Action(ActionType type, int loanId, int bookId, int memberId, boolean handedOver) {
    }

    private record Handout(int consumed, List<Handoff> handoffs) {
        static Handout none() {
            return new Handout(0, List.of());
        }
    }

    private record ReturnResult(Loan loan, int fine, long daysLate, Handout handout) {
    }

    private record BookChange(Book before, Book after, Handout handout) {
    }

    private final Database db;
    private final Clock clock;
    private final BookDao books;
    private final MemberDao members;
    private final LoanDao loans;
    private final ReservationDao reservations;

    private final BookIndex index = new BookIndex();
    private final Map<Integer, LinkedQueue<Integer>> waitlists = new HashMap<>();
    private final LinkedStack<Action> undoStack = new LinkedStack<>();

    public LibraryService(Database db) {
        this(db, Clock.systemDefaultZone());
    }

    public LibraryService(Database db, Clock clock) {
        this.db = db;
        this.clock = clock;
        this.books = new BookDao(db.connection());
        this.members = new MemberDao(db.connection());
        this.loans = new LoanDao(db.connection());
        this.reservations = new ReservationDao(db.connection());
        reloadMemoryState();
    }

    /** Rebuilds the search trees and waitlist queues from the database. */
    public synchronized void reloadMemoryState() {
        db.read(() -> {
            index.rebuild(books.findAll());
            waitlists.clear();
            for (Reservation r : reservations.findAllInOrder()) {
                waitlists.computeIfAbsent(r.bookId(), k -> new LinkedQueue<>()).enqueue(r.memberId());
            }
            return null;
        });
    }

    // ------------------------------------------------------------------ books

    public synchronized Book addBook(String isbn, String title, String author, int year, int copies) {
        String cleanIsbn = validIsbn(isbn);
        String cleanTitle = requireText("Title", title, 200);
        String cleanAuthor = requireText("Author", author, 120);
        validateYear(year);
        if (copies < 1 || copies > 1000) {
            throw new LibraryException("Copies must be between 1 and 1000");
        }
        Book saved = db.inTransaction(() -> {
            if (books.findByIsbn(cleanIsbn).isPresent()) {
                throw new LibraryException("A book with ISBN " + cleanIsbn + " already exists");
            }
            int id = books.insert(new Book(0, cleanIsbn, cleanTitle, cleanAuthor, year, copies, copies));
            return new Book(id, cleanIsbn, cleanTitle, cleanAuthor, year, copies, copies);
        });
        index.add(saved);
        return saved;
    }

    public synchronized Book updateBook(int bookId, String isbn, String title, String author,
                                        int year, int totalCopies) {
        String cleanIsbn = validIsbn(isbn);
        String cleanTitle = requireText("Title", title, 200);
        String cleanAuthor = requireText("Author", author, 120);
        validateYear(year);
        BookChange change = db.inTransaction(() -> {
            Book before = requireBook(bookId);
            if (books.findByIsbn(cleanIsbn).filter(b -> b.id() != bookId).isPresent()) {
                throw new LibraryException("Another book already uses ISBN " + cleanIsbn);
            }
            int onLoan = before.totalCopies() - before.availableCopies();
            if (totalCopies < Math.max(1, onLoan)) {
                throw new LibraryException("Total copies cannot be below " + Math.max(1, onLoan)
                        + " (copies currently on loan, minimum 1)");
            }
            Book after = new Book(bookId, cleanIsbn, cleanTitle, cleanAuthor, year,
                    totalCopies, totalCopies - onLoan);
            books.update(after);
            Handout handout = after.availableCopies() > before.availableCopies()
                    ? handOutToWaiters(bookId) : Handout.none();
            return new BookChange(before, after, handout);
        });
        index.remove(change.before());
        index.add(change.after());
        applyHandout(bookId, change.handout());
        return db.read(() -> books.findById(bookId)).orElseThrow();
    }

    public synchronized void deleteBook(int bookId) {
        Book removed = db.inTransaction(() -> {
            Book book = requireBook(bookId);
            if (loans.countForBook(bookId) > 0) {
                throw new LibraryException("Cannot delete a book that has loan history");
            }
            books.delete(bookId);
            return book;
        });
        index.remove(removed);
        waitlists.remove(bookId);
    }

    public synchronized Optional<Book> getBook(int bookId) {
        return db.read(() -> books.findById(bookId));
    }

    public synchronized List<Book> listBooks() {
        return db.read(books::findAll);
    }

    // ----------------------------------------------------------------- search

    /** ISBN lookup through the ISBN tree: O(log n). */
    public synchronized Optional<Book> findByIsbn(String isbn) {
        List<Integer> ids = index.findByIsbn(isbn);
        return ids.isEmpty() ? Optional.empty() : db.read(() -> books.findById(ids.get(0)));
    }

    /** Title prefix search through the title tree: O(log n + k). */
    public synchronized List<Book> searchTitlePrefix(String prefix) {
        List<Integer> ids = index.searchTitlePrefix(prefix);
        return db.read(() -> books.findByIds(ids));
    }

    /** Author prefix search through the author tree: O(log n + k). */
    public synchronized List<Book> searchAuthorPrefix(String prefix) {
        List<Integer> ids = index.searchAuthorPrefix(prefix);
        return db.read(() -> books.findByIds(ids));
    }

    /** Substring search done in SQL (a BST cannot answer "contains" queries). */
    public synchronized List<Book> searchTitleContains(String text) {
        return db.read(() -> books.searchTitleContains(text));
    }

    // ---------------------------------------------------------------- members

    public synchronized Member addMember(String name, String email, int maxLoans) {
        String cleanName = requireText("Name", name, 100);
        String cleanEmail = requireText("Email", email, 150).toLowerCase();
        if (!EMAIL.matcher(cleanEmail).matches()) {
            throw new LibraryException("Invalid email address: " + email);
        }
        validateMaxLoans(maxLoans);
        LocalDate today = LocalDate.now(clock);
        return db.inTransaction(() -> {
            if (members.findByEmail(cleanEmail).isPresent()) {
                throw new LibraryException("A member with email " + cleanEmail + " already exists");
            }
            int id = members.insert(new Member(0, cleanName, cleanEmail, today, maxLoans));
            return new Member(id, cleanName, cleanEmail, today, maxLoans);
        });
    }

    public synchronized Member updateMember(int memberId, String name, String email, int maxLoans) {
        String cleanName = requireText("Name", name, 100);
        String cleanEmail = requireText("Email", email, 150).toLowerCase();
        if (!EMAIL.matcher(cleanEmail).matches()) {
            throw new LibraryException("Invalid email address: " + email);
        }
        validateMaxLoans(maxLoans);
        return db.inTransaction(() -> {
            Member before = requireMember(memberId);
            if (members.findByEmail(cleanEmail).filter(m -> m.id() != memberId).isPresent()) {
                throw new LibraryException("Another member already uses email " + cleanEmail);
            }
            Member after = new Member(memberId, cleanName, cleanEmail, before.joinedAt(), maxLoans);
            members.update(after);
            return after;
        });
    }

    public synchronized void deleteMember(int memberId) {
        db.inTransaction(() -> {
            requireMember(memberId);
            if (loans.countForMember(memberId) > 0) {
                throw new LibraryException("Cannot delete a member who has loan history");
            }
            members.delete(memberId);
            return null;
        });
        for (LinkedQueue<Integer> queue : waitlists.values()) {
            queue.removeIf(m -> m == memberId);
        }
    }

    public synchronized Optional<Member> getMember(int memberId) {
        return db.read(() -> members.findById(memberId));
    }

    public synchronized List<Member> listMembers() {
        return db.read(members::findAll);
    }

    // ------------------------------------------------------- borrow and return

    /**
     * Borrow a book. If a copy is free the loan is created (copy count and loan row change in
     * one transaction); otherwise the member joins the book's FIFO waitlist.
     */
    public synchronized BorrowOutcome borrow(int memberId, int bookId) {
        BorrowOutcome outcome = db.inTransaction(() -> {
            Member member = requireMember(memberId);
            Book book = requireBook(bookId);
            if (loans.findActive(bookId, memberId).isPresent()) {
                throw new LibraryException("Member " + memberId + " already has this book on loan");
            }
            if (loans.countActiveByMember(memberId) >= member.maxLoans()) {
                throw new LibraryException("Loan limit reached (" + member.maxLoans() + " books)");
            }
            if (book.availableCopies() > 0) {
                int loanId = doBorrow(memberId, bookId);
                return BorrowOutcome.borrowed(loanId, LocalDate.now(clock).plusDays(LOAN_DAYS));
            }
            if (reservations.exists(bookId, memberId)) {
                throw new LibraryException("Member " + memberId + " is already on the waitlist for this book");
            }
            reservations.insert(bookId, memberId);
            return BorrowOutcome.waitlisted(queueSize(bookId) + 1);
        });
        if (outcome.status() == BorrowOutcome.Status.BORROWED) {
            undoStack.push(new Action(ActionType.BORROW, outcome.loanId(), bookId, memberId, false));
        } else {
            waitlists.computeIfAbsent(bookId, k -> new LinkedQueue<>()).enqueue(memberId);
        }
        return outcome;
    }

    /**
     * Return a loan: compute the fine, put the copy back and, if people are waiting, hand the
     * copy to the first eligible member of the waitlist. All of it is one transaction.
     */
    public synchronized ReturnOutcome returnBook(int loanId) {
        ReturnResult result = db.inTransaction(() -> {
            Loan loan = loans.findById(loanId)
                    .orElseThrow(() -> new LibraryException("Unknown loan id " + loanId));
            if (!loan.isActive()) {
                throw new LibraryException("Loan " + loanId + " was already returned");
            }
            LocalDate today = LocalDate.now(clock);
            long late = Math.max(0, ChronoUnit.DAYS.between(loan.dueDate(), today));
            int fine = Math.toIntExact(late * FINE_PER_DAY_CENTS);
            if (!loans.close(loanId, today, fine) || !books.incrementAvailable(loan.bookId())) {
                throw new LibraryException("Inconsistent data while returning loan " + loanId);
            }
            return new ReturnResult(loan, fine, late, handOutToWaiters(loan.bookId()));
        });
        Loan loan = result.loan();
        applyHandout(loan.bookId(), result.handout());
        undoStack.push(new Action(ActionType.RETURN, loanId, loan.bookId(), loan.memberId(),
                !result.handout().handoffs().isEmpty()));
        return new ReturnOutcome(loanId, result.fine(), result.daysLate(), result.handout().handoffs());
    }

    public synchronized void cancelReservation(int memberId, int bookId) {
        db.inTransaction(() -> {
            if (!reservations.delete(bookId, memberId)) {
                throw new LibraryException("Member " + memberId + " is not on the waitlist for book " + bookId);
            }
            return null;
        });
        LinkedQueue<Integer> queue = waitlists.get(bookId);
        if (queue != null) {
            queue.removeIf(m -> m == memberId);
        }
    }

    /**
     * Undoes the most recent borrow or return (LIFO). An action that can no longer be undone
     * (for example the copy was already passed to someone else) is discarded from the history
     * and reported with an exception.
     */
    public synchronized String undoLast() {
        if (undoStack.isEmpty()) {
            throw new LibraryException("Nothing to undo");
        }
        Action action = undoStack.peek();
        Handout handout;
        try {
            handout = db.inTransaction(() -> undoInTransaction(action));
        } catch (LibraryException e) {
            undoStack.pop();
            throw new LibraryException(e.getMessage() + " (action removed from the undo history)", e);
        }
        undoStack.pop();
        applyHandout(action.bookId(), handout);
        String text = action.type() == ActionType.BORROW
                ? "Undid borrow: loan " + action.loanId() + " cancelled"
                : "Undid return: loan " + action.loanId() + " is active again";
        if (!handout.handoffs().isEmpty()) {
            text += "; the freed copy went to member " + handout.handoffs().get(0).memberId();
        }
        return text;
    }

    private Handout undoInTransaction(Action a) throws SQLException {
        if (a.type() == ActionType.BORROW) {
            Loan loan = loans.findById(a.loanId())
                    .orElseThrow(() -> new LibraryException("Cannot undo borrow: the loan no longer exists"));
            if (!loan.isActive()) {
                throw new LibraryException("Cannot undo borrow: the book has already been returned");
            }
            loans.delete(a.loanId());
            books.incrementAvailable(a.bookId());
            return handOutToWaiters(a.bookId());
        }
        if (a.handedOver()) {
            throw new LibraryException("Cannot undo return: the copy was already passed to the next member");
        }
        if (!books.decrementAvailable(a.bookId())) {
            throw new LibraryException("Cannot undo return: the copy has been borrowed by someone else");
        }
        if (!loans.reopen(a.loanId())) {
            throw new LibraryException("Cannot undo return: the loan is not in a returned state");
        }
        return Handout.none();
    }

    // ---------------------------------------------------------------- queries

    public synchronized List<Loan> activeLoansOf(int memberId) {
        return db.read(() -> loans.findActiveByMember(memberId));
    }

    public synchronized List<Loan> overdueLoans() {
        return db.read(() -> loans.findOverdue(LocalDate.now(clock)));
    }

    /** Member ids waiting for the book, in FIFO order. */
    public synchronized List<Integer> waitlistOf(int bookId) {
        LinkedQueue<Integer> queue = waitlists.get(bookId);
        return queue == null ? List.of() : queue.toList();
    }

    public synchronized int undoHistorySize() {
        return undoStack.size();
    }

    public synchronized int titleTreeHeight() {
        return index.titleTreeHeight();
    }

    // ---------------------------------------------------------------- helpers

    private int doBorrow(int memberId, int bookId) throws SQLException {
        if (!books.decrementAvailable(bookId)) {
            throw new LibraryException("No copy of book " + bookId + " is available");
        }
        LocalDate today = LocalDate.now(clock);
        return loans.insert(bookId, memberId, today, today.plusDays(LOAN_DAYS));
    }

    /**
     * Gives free copies to the head of the waitlist (inside the caller's transaction). Waiters
     * who can no longer borrow (limit reached, deleted) are dropped from the waitlist.
     * The in-memory queue is changed afterwards by {@link #applyHandout}.
     */
    private Handout handOutToWaiters(int bookId) throws SQLException {
        LinkedQueue<Integer> queue = waitlists.get(bookId);
        if (queue == null || queue.isEmpty()) {
            return Handout.none();
        }
        int free = requireBook(bookId).availableCopies();
        int consumed = 0;
        List<Handoff> handoffs = new ArrayList<>();
        for (int waiterId : queue.toList()) {
            if (free <= 0) {
                break;
            }
            consumed++;
            reservations.delete(bookId, waiterId);
            Optional<Member> waiter = members.findById(waiterId);
            if (waiter.isEmpty()
                    || loans.countActiveByMember(waiterId) >= waiter.get().maxLoans()
                    || loans.findActive(bookId, waiterId).isPresent()) {
                continue;
            }
            handoffs.add(new Handoff(waiterId, doBorrow(waiterId, bookId)));
            free--;
        }
        return new Handout(consumed, handoffs);
    }

    private void applyHandout(int bookId, Handout handout) {
        LinkedQueue<Integer> queue = waitlists.get(bookId);
        for (int i = 0; i < handout.consumed() && queue != null && !queue.isEmpty(); i++) {
            queue.dequeue();
        }
    }

    private int queueSize(int bookId) {
        LinkedQueue<Integer> queue = waitlists.get(bookId);
        return queue == null ? 0 : queue.size();
    }

    private Book requireBook(int bookId) throws SQLException {
        return books.findById(bookId).orElseThrow(() -> new LibraryException("Unknown book id " + bookId));
    }

    private Member requireMember(int memberId) throws SQLException {
        return members.findById(memberId).orElseThrow(() -> new LibraryException("Unknown member id " + memberId));
    }

    private static String requireText(String field, String value, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new LibraryException(field + " must not be empty");
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new LibraryException(field + " is longer than " + maxLength + " characters");
        }
        return trimmed;
    }

    private static String validIsbn(String isbn) {
        if (isbn == null) {
            throw new LibraryException("ISBN must not be empty");
        }
        String normalized = BookIndex.normalizeIsbn(isbn);
        if (!ISBN.matcher(normalized).matches()) {
            throw new LibraryException("ISBN must have 10 or 13 digits: " + isbn);
        }
        return normalized;
    }

    private static void validateYear(int year) {
        if (year < 1400 || year > 2100) {
            throw new LibraryException("Publication year must be between 1400 and 2100");
        }
    }

    private static void validateMaxLoans(int maxLoans) {
        if (maxLoans < 1 || maxLoans > 20) {
            throw new LibraryException("Loan limit must be between 1 and 20");
        }
    }
}
