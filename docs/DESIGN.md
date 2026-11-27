# Design Document

## 1. Goals

Manage books, members and borrowing efficiently by combining data structures (stacks, queues, binary search
trees) with a relational database (SQL, relationships, indexes, transactions).

## 2. Architecture

```
            +---------------------------+
            |  App (console menu/demo)  |
            +-------------+-------------+
                          |
            +-------------v-------------+
            |      LibraryService       |   business rules, validation, transactions
            +--+-----------+----------+-+
               |           |          |
   +-----------v--+  +-----v------+  +v---------------------------+
   |  BookIndex   |  | Waitlists  |  |  Undo history              |
   |  3 x BST     |  | LinkedQueue|  |  LinkedStack<Action>       |
   | (ids only)   |  | per book   |  |                            |
   +--------------+  +-----+------+  +----------------------------+
                           |
            +--------------v--------------+
            |  DAOs (prepared statements) |
            +--------------+--------------+
                           |
            +--------------v--------------+
            |  Database (H2, JDBC)        |   source of truth
            +-----------------------------+
```

**Rule that keeps everything consistent:** the database is the source of truth. A change is made inside a
transaction first; the in-memory structures (BST index, waitlist queues, undo stack) are updated only after the
commit succeeds. A rollback therefore never leaves the memory structures ahead of the database. On start-up the
trees and queues are rebuilt from the database.

## 3. Database design

```
members (member_id PK, name, email UNIQUE, joined_at, max_loans)
books   (book_id PK, isbn UNIQUE, title, author, publication_year, total_copies, available_copies)
loans   (loan_id PK, book_id FK, member_id FK, borrowed_at, due_date, returned_at NULL, fine_cents)
reservations (reservation_id PK, book_id FK, member_id FK, created_at, UNIQUE(book_id, member_id))
```

Relationships

| Relationship | Meaning |
|---|---|
| members 1 - N loans N - 1 books | a loan connects one member to one book; many-to-many between members and books is resolved by `loans` |
| members 1 - N reservations N - 1 books | the waitlist; `ON DELETE CASCADE` removes entries when a member or book disappears |

Integrity rules enforced by the database itself

* foreign keys (no loan for an unknown book or member; books or members with loan history cannot be deleted)
* `CHECK (available_copies >= 0 AND available_copies <= total_copies)`
* `UNIQUE` ISBN and e-mail, `UNIQUE (book_id, member_id)` on reservations
* `CHECK (due_date >= borrowed_at)`, `CHECK (max_loans > 0)`, `CHECK (fine_cents >= 0)`

Indexes

| Index | Serves |
|---|---|
| UNIQUE on `books.isbn` (automatic) | ISBN lookup, duplicate check |
| `idx_books_title`, `idx_books_author` | title / author equality and prefix `LIKE 'abc%'` |
| `idx_loans_member_active (member_id, returned_at)` | "active loans of a member" and the loan-limit check |
| `idx_loans_book_active (book_id, returned_at)` | "is this book on loan" and per-book history |
| `idx_loans_due_date` | overdue report |
| `idx_res_book_created (book_id, created_at)` | waitlist order |

## 4. Data structures

| Structure | Class | Used for | Complexity |
|---|---|---|---|
| Binary search tree | `BinarySearchTree` (inside `BookIndex`) | search by title, author, ISBN | get/put/remove `O(h)`; prefix search `O(h + k)` |
| Queue (FIFO) | `LinkedQueue` | waitlist per book: longest-waiting member gets the next copy | enqueue/dequeue `O(1)` |
| Stack (LIFO) | `LinkedStack` | undo history of borrow/return actions | push/pop `O(1)` |

All three are implemented from scratch (no `java.util` collections as the structure itself).

### Binary search tree

* Each node holds a key and a **list of values**, because several books can share a title or an author.
* Three trees: title (lower-case), author (lower-case), ISBN (digits only, hyphens removed).
* The trees store **book ids only**. Details such as `available_copies` are read from the database, so search results
  are never stale.
* **Prefix search** uses a range query `[prefix, prefix + '\uffff')`, which visits only the matching part of the tree.
* **Balance:** a plain BST degenerates to a linked list when keys arrive sorted (a test demonstrates this: 500 sorted
  inserts give height 500). `BinarySearchTree.bulkLoad` therefore builds the tree from a sorted list by inserting the
  middle element first, which gives height about `log2 n`. The index is bulk-loaded at start-up; later single inserts
  (new books) behave well for ordinary data. A self-balancing tree (AVL / red-black) would be the next step if books were
  added in sorted order in large batches.
* Deleting a node handles all three cases (leaf, one child, two children via the in-order successor).

### Queue: waitlist

When a member asks for a book with no free copy, a row is inserted in `reservations` and the member id is enqueued.
When a copy comes back (return, undo of a borrow, or more copies added) the service walks the queue from the head and
gives the copy to the first member who can still borrow it. Members who reached their loan limit in the meantime or no
longer exist are dropped from the waitlist. The queue is rebuilt from `reservations` (ordered by `created_at, id`) on
start-up, so it survives restarts.

### Stack: undo

Every successful direct borrow or return pushes an `Action`. `undoLast()` looks at the top:

* undo **borrow**: delete the loan, put the copy back, then offer it to the waitlist
* undo **return**: re-open the loan and take the copy off the shelf, **unless** the copy was already handed to another
  member (refused, because undoing would break their loan)

An action that cannot be undone is removed from the history so it does not block older ones.

## 5. Transaction management

`Database.inTransaction` switches off auto-commit, commits on success and rolls back on any exception.

**Borrow** (one transaction): load member and book, check rules (no duplicate loan, loan limit), then
`UPDATE books SET available_copies = available_copies - 1 WHERE book_id = ? AND available_copies > 0` followed by
`INSERT INTO loans`. The `WHERE available_copies > 0` guard makes check-and-take a single atomic statement, so the last
copy can never be given twice, and the `CHECK` constraint is a second safety net.

**Return** (one transaction): close the loan with the computed fine, increment the copy count, and hand the copy to the
waitlist. If any step fails everything rolls back.

`LibraryService` methods are `synchronized` and use a single JDBC connection, which is sufficient for this
single-process application.

## 6. Business rules

| Rule | Value |
|---|---|
| Loan period | 14 days |
| Fine | 0.25 per day after the due date (stored as integer cents) |
| Loan limit | per member (`max_loans`, default 3) |
| Same book twice | not allowed while the first loan is active |
| Delete book / member | not allowed once they have loan history |
| ISBN | 10 or 13 digits, hyphens and spaces ignored |

## 7. Limitations and possible extensions

* Single process / single connection; a server deployment would use a connection pool and row-level locking.
* The BST index is kept in memory (rebuilt at start-up, `O(n log n)`), which is fine for a library-sized catalogue.
* ISBN check digits are not verified, only the format.
* Substring search (`LIKE '%x%'`) goes to SQL because a BST cannot answer it; a trie or full-text index would be the extension.
