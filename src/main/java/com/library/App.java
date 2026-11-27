package com.library;

import com.library.db.Database;
import com.library.model.Book;
import com.library.model.Loan;
import com.library.model.Member;
import com.library.service.BorrowOutcome;
import com.library.service.Handoff;
import com.library.service.LibraryException;
import com.library.service.LibraryService;
import com.library.service.ReturnOutcome;
import com.library.util.AdjustableClock;

import java.time.LocalDate;
import java.util.List;
import java.util.Scanner;

/**
 * Console front end.
 * <pre>
 *   mvn compile exec:java                           interactive menu (data kept in ./data)
 *   mvn compile exec:java -Dexec.args="--demo"      scripted walk-through on a throw-away database
 * </pre>
 */
public final class App {

    private final LibraryService service;
    private final Scanner in = new Scanner(System.in);

    private App(LibraryService service) {
        this.service = service;
    }

    public static void main(String[] args) {
        if (args.length > 0 && args[0].equals("--demo")) {
            runDemo();
            return;
        }
        try (Database db = Database.file("./data/library")) {
            if (db.read(() -> new com.library.db.BookDao(db.connection()).count()) == 0) {
                db.runResourceScript("/sample_data.sql");
                System.out.println("Empty database: sample data loaded.");
            }
            new App(new LibraryService(db)).menuLoop();
        }
    }

    // ------------------------------------------------------------------ menu

    private void menuLoop() {
        while (true) {
            System.out.println("""

                    === Library Management System ===
                     1) List all books            2) Search books
                     3) Add book                  4) Add member
                     5) List members              6) Borrow a book
                     7) Return a book (loan id)   8) Member's active loans
                     9) Overdue loans            10) Waitlist of a book
                    11) Cancel reservation       12) Undo last borrow/return
                    13) Delete book              14) Delete member
                     0) Exit""");
            int choice = readInt("Choice");
            if (choice == 0) {
                System.out.println("Goodbye.");
                return;
            }
            try {
                handle(choice);
            } catch (LibraryException e) {
                System.out.println("Error: " + e.getMessage());
            }
        }
    }

    private void handle(int choice) {
        switch (choice) {
            case 1 -> printBooks(service.listBooks());
            case 2 -> search();
            case 3 -> {
                Book b = service.addBook(readLine("ISBN"), readLine("Title"), readLine("Author"),
                        readInt("Year"), readInt("Copies"));
                System.out.println("Added book #" + b.id());
            }
            case 4 -> {
                Member m = service.addMember(readLine("Name"), readLine("Email"), readInt("Loan limit"));
                System.out.println("Added member #" + m.id());
            }
            case 5 -> service.listMembers().forEach(m -> System.out.printf("%-4d %-20s %-26s limit %d%n",
                    m.id(), m.name(), m.email(), m.maxLoans()));
            case 6 -> {
                BorrowOutcome o = service.borrow(readInt("Member id"), readInt("Book id"));
                System.out.println(describe(o));
            }
            case 7 -> {
                ReturnOutcome r = service.returnBook(readInt("Loan id"));
                System.out.println(describe(r));
            }
            case 8 -> printLoans(service.activeLoansOf(readInt("Member id")));
            case 9 -> printLoans(service.overdueLoans());
            case 10 -> System.out.println("Waitlist (first to last): " + service.waitlistOf(readInt("Book id")));
            case 11 -> {
                service.cancelReservation(readInt("Member id"), readInt("Book id"));
                System.out.println("Reservation cancelled.");
            }
            case 12 -> System.out.println(service.undoLast());
            case 13 -> {
                service.deleteBook(readInt("Book id"));
                System.out.println("Book deleted.");
            }
            case 14 -> {
                service.deleteMember(readInt("Member id"));
                System.out.println("Member deleted.");
            }
            default -> System.out.println("Unknown option.");
        }
    }

    private void search() {
        int mode = readInt("Search by 1) ISBN  2) title prefix  3) author prefix  4) title contains");
        String text = readLine("Text");
        switch (mode) {
            case 1 -> printBooks(service.findByIsbn(text).map(List::of).orElse(List.of()));
            case 2 -> printBooks(service.searchTitlePrefix(text));
            case 3 -> printBooks(service.searchAuthorPrefix(text));
            case 4 -> printBooks(service.searchTitleContains(text));
            default -> System.out.println("Unknown search mode.");
        }
    }

    private static String describe(BorrowOutcome o) {
        return o.status() == BorrowOutcome.Status.BORROWED
                ? "Borrowed. Loan #" + o.loanId() + ", due " + o.dueDate()
                : "No copy available. Added to the waitlist at position " + o.waitlistPosition();
    }

    private static String describe(ReturnOutcome r) {
        StringBuilder sb = new StringBuilder("Returned loan #" + r.loanId());
        if (r.fineCents() > 0) {
            sb.append(String.format(" - %d day(s) late, fine %.2f", r.daysOverdue(), r.fineCents() / 100.0));
        }
        for (Handoff h : r.handoffs()) {
            sb.append(". Copy passed to waiting member ").append(h.memberId())
              .append(" (loan #").append(h.loanId()).append(")");
        }
        return sb.toString();
    }

    private static void printBooks(List<Book> books) {
        if (books.isEmpty()) {
            System.out.println("(no books found)");
            return;
        }
        System.out.printf("%-4s %-15s %-42s %-22s %-5s %s%n", "ID", "ISBN", "Title", "Author", "Year", "Avail");
        for (Book b : books) {
            System.out.printf("%-4d %-15s %-42s %-22s %-5d %d/%d%n", b.id(), b.isbn(),
                    truncate(b.title(), 42), truncate(b.author(), 22), b.publicationYear(),
                    b.availableCopies(), b.totalCopies());
        }
    }

    private static void printLoans(List<Loan> loans) {
        if (loans.isEmpty()) {
            System.out.println("(no loans)");
            return;
        }
        for (Loan l : loans) {
            System.out.printf("loan #%-4d book %-4d member %-4d borrowed %s due %s%n",
                    l.id(), l.bookId(), l.memberId(), l.borrowedAt(), l.dueDate());
        }
    }

    private static String truncate(String s, int max) {
        return s.length() <= max ? s : s.substring(0, max - 1) + "~";
    }

    private int readInt(String prompt) {
        while (true) {
            String text = readLine(prompt);
            try {
                return Integer.parseInt(text.trim());
            } catch (NumberFormatException e) {
                System.out.println("Please enter a whole number.");
            }
        }
    }

    private String readLine(String prompt) {
        System.out.print(prompt + ": ");
        if (!in.hasNextLine()) {
            System.out.println();
            System.exit(0);
        }
        return in.nextLine();
    }

    // ------------------------------------------------------------------ demo

    private static void runDemo() {
        try (Database db = Database.inMemory()) {
            AdjustableClock clock = new AdjustableClock(LocalDate.of(2026, 11, 27));
            LibraryService svc = new LibraryService(db, clock);

            step("1. Add books and members");
            Book algo = svc.addBook("978-0-262-03384-8", "Introduction to Algorithms", "Thomas H. Cormen", 2009, 1);
            svc.addBook("9780321573513", "Algorithms", "Robert Sedgewick", 2011, 2);
            svc.addBook("9780132350884", "Clean Code", "Robert C. Martin", 2008, 2);
            Member ann = svc.addMember("Ann", "ann@example.com", 3);
            Member bob = svc.addMember("Bob", "bob@example.com", 3);
            Member cy = svc.addMember("Cy", "cy@example.com", 3);
            printBooks(svc.listBooks());

            step("2. Search with the binary search trees");
            System.out.println("ISBN 9780132350884 -> " + svc.findByIsbn("9780132350884").orElseThrow().title());
            System.out.println("Title prefix 'alg' -> " + titles(svc.searchTitlePrefix("alg")));
            System.out.println("Author prefix 'robert' -> " + titles(svc.searchAuthorPrefix("robert")));
            System.out.println("Title contains 'algorithms' (SQL) -> " + titles(svc.searchTitleContains("algorithms")));

            step("3. Borrow the only copy, then two members join the waitlist (queue)");
            BorrowOutcome first = svc.borrow(ann.id(), algo.id());
            System.out.println("Ann: " + describe(first));
            System.out.println("Bob: " + describe(svc.borrow(bob.id(), algo.id())));
            System.out.println("Cy:  " + describe(svc.borrow(cy.id(), algo.id())));
            System.out.println("Waitlist: " + svc.waitlistOf(algo.id()));

            step("4. Business rule: the same member cannot borrow the same book twice");
            try {
                svc.borrow(ann.id(), algo.id());
            } catch (LibraryException e) {
                System.out.println("Rejected: " + e.getMessage());
            }

            step("5. Ann returns 20 days later (6 days late); the copy goes to Bob");
            clock.advanceDays(20);
            System.out.println(describe(svc.returnBook(first.loanId())));
            System.out.println("Waitlist now: " + svc.waitlistOf(algo.id()));

            step("6. Undo (stack): the return can no longer be undone because Bob already has the copy");
            try {
                svc.undoLast();
            } catch (LibraryException e) {
                System.out.println("Rejected: " + e.getMessage());
            }

            step("7. Undo a plain borrow");
            BorrowOutcome clean = svc.borrow(cy.id(), svc.searchTitlePrefix("clean").get(0).id());
            System.out.println("Cy: " + describe(clean));
            System.out.println(svc.undoLast());
            printLoans(svc.activeLoansOf(cy.id()));

            step("8. Overdue report 15 days later");
            clock.advanceDays(15);
            printLoans(svc.overdueLoans());
        }
    }

    private static void step(String title) {
        System.out.println("\n--- " + title + " ---");
    }

    private static List<String> titles(List<Book> books) {
        return books.stream().map(Book::title).toList();
    }
}
