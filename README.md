<<<<<<< HEAD
# Advanced Library Management System

A Java 21 library system that combines **data structures** (stacks, queues, binary search trees) with a
**SQL database** (H2): books, members, loans, waitlists, fines, undo, and fast search.

| Course | Where it shows up |
|---|---|
| Data Structures | `LinkedStack` (undo history), `LinkedQueue` (FIFO waitlist), `BinarySearchTree` (search by title / author / ISBN) |
| Database Systems | `sql/schema.sql` (relationships, constraints, indexes), transactions in `LibraryService`, `sql/queries.sql` (CRUD, joins, reports, `EXPLAIN`) |

## Requirements

* JDK 21
* Maven 3.9+ (downloads H2 and JUnit automatically)

## Run it

```bash
mvn test                                         # 50 automated tests
mvn compile exec:java                            # interactive menu (data saved in ./data)
mvn compile exec:java -Dexec.args="--demo"       # scripted walk-through, throw-away database
mvn compile exec:java -Dexec.mainClass=com.library.Benchmark   # regenerates docs/benchmark-results.md
```

The interactive mode loads sample data the first time it starts. Delete the `data/` folder to reset it.

## Features

* **Books and members:** add, update, delete, list, with input validation (ISBN format, e-mail, copy counts, loan limits).
* **Search:** ISBN, title prefix and author prefix through binary search trees (`O(log n + k)`); title substring through SQL.
* **Borrowing:** 14-day loans, per-member loan limit, no duplicate loans of the same book.
* **Waitlist (queue):** when no copy is free the member joins a FIFO queue; a returned copy goes to the first eligible member automatically.
* **Returns and fines:** 0.25 per late day, computed on return.
* **Undo (stack):** undo the last borrow or return; refused when it can no longer be done safely.
* **Overdue report, loan history, persistence** (the waitlist is stored in the database and rebuilt on start-up).

## Project layout

```
sql/
  schema.sql          tables, foreign keys, CHECK/UNIQUE constraints, indexes
  sample_data.sql     demo data
  queries.sql         the SQL query set (CRUD, transactions, joins, reports, EXPLAIN)
src/main/java/com/library/
  ds/                 LinkedStack, LinkedQueue, BinarySearchTree
  db/                 Database (connection + transactions), BookDao, MemberDao, LoanDao, ReservationDao
  service/            LibraryService, BookIndex, outcome records
  model/              Book, Member, Loan, Reservation
  util/               AdjustableClock (simulated dates for tests and demo)
  App.java            console menu and --demo
  Benchmark.java      performance measurements
src/test/java/        JUnit 5 tests
docs/
  DESIGN.md           architecture and data-structure design document
  PERFORMANCE.md      performance report and optimisations
  benchmark-results.md  raw output of the benchmark
```

## Documents

* [Design document](docs/DESIGN.md)
* [Performance report](docs/PERFORMANCE.md)
* [SQL queries](sql/queries.sql)

## Testing

`mvn test` runs 50 tests: data-structure edge cases (empty structures, duplicate keys, removal of leaf / one-child /
two-child nodes, balance), schema constraints, transaction rollback, every borrow / return / waitlist / undo rule,
validation errors, and the whole `sql/queries.sql` file against the real schema.
=======
# Library-Management-System
>>>>>>> 87e348ee5995fb0c5bc2fb49080bba8f48c68730
