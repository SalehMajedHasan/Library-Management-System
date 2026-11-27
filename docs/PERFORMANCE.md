# Performance Report

## 1. What was measured

`com.library.Benchmark` fills an in-memory database with 1,000 / 10,000 / 50,000 books (plus twice as many loans and
n/20 members) and measures the average time of one operation:

* find a book by ISBN: **BST** vs **SQL with index** vs **SQL without index** vs **linear scan of a list**
* title prefix search returning 10 books: same four methods
* "active loans of one member": SQL with and without the composite index

The "without index" tables are copies made with `CREATE TABLE ... AS SELECT`, which keeps the rows but no indexes.
Raw output: [benchmark-results.md](benchmark-results.md). Regenerate it with
`mvn compile exec:java -Dexec.mainClass=com.library.Benchmark`.

## 2. Results (50,000 books, 100,000 loans)

Average microseconds per operation, measured on the development machine (Linux, 1 CPU thread, Java 21):

| Operation | BST | SQL, indexed | SQL, no index | Linear scan |
|---|---:|---:|---:|---:|
| Find one book by ISBN | 4.8 | 11.3 | 5,622.9 | 350.7 |
| Title prefix search (10 hits) | 3.5 | 28.0 | 3,650.3 | 1,589.5 |
| Active loans of one member | - | 9.7 | 4,145.1 | - |

Speed-up from the optimisations at 50,000 books:

| Optimisation | Before | After | Speed-up |
|---|---:|---:|---:|
| Index on `isbn` (UNIQUE) | 5,622.9 us | 11.3 us | ~500x |
| Index on `title` for prefix search | 3,650.3 us | 28.0 us | ~130x |
| Composite index `(member_id, returned_at)` | 4,145.1 us | 9.7 us | ~430x |
| BST instead of linear scan (ISBN) | 350.7 us | 4.8 us | ~70x |

How the cost grows with the catalogue size (ISBN lookup, microseconds):

| Books | BST | SQL, indexed | SQL, no index | Linear scan |
|---:|---:|---:|---:|---:|
| 1,000 | 16.3 | 73.6 | 560.1 | 62.6 |
| 10,000 | 8.1 | 24.0 | 1,015.7 | 137.8 |
| 50,000 | 4.8 | 11.3 | 5,622.9 | 350.7 |

The unindexed and linear-scan columns grow roughly in proportion to the number of rows (`O(n)`), while the indexed and
BST columns stay almost flat (`O(log n)`). The 1,000-book row is dominated by JVM warm-up (the first measurements run
before the JIT compiler has optimised the code), so its absolute values are less reliable than the larger runs; the
trend across sizes is what matters. Numbers vary between machines and runs.

The query plans in `benchmark-results.md` confirm the reason: the indexed queries use `CONSTRAINT_INDEX_3` and
`IDX_LOANS_MEMBER_ACTIVE`, the others show `tableScan`.

## 3. Optimisations applied

**Database**

1. **Indexes chosen from the actual queries** (see `sql/schema.sql`): ISBN (unique), title, author, loans by
   `(member_id, returned_at)` and `(book_id, returned_at)`, loans by due date, reservations by `(book_id, created_at)`.
   The composite index covers both the member filter and the `returned_at IS NULL` test, so the loan-limit check
   executed on every borrow is an index lookup.
2. **Atomic guarded updates** (`... WHERE available_copies > 0`) replace "SELECT then UPDATE": one statement instead of
   two, and no race between the check and the change.
3. **One query for many ids** (`WHERE book_id IN (...)`) when the BST returns several matches, instead of one query per
   book (avoids the N+1 pattern).
4. **Prepared statements everywhere** (parsing and planning reused, no SQL injection).
5. **Batching in one transaction** when loading data: a single commit for tens of thousands of rows.
6. **Selective use of SQL:** substring search (`LIKE '%x%'`) cannot use a B-tree index, so it is documented as a full scan
   in `sql/queries.sql` and kept as a separate, explicit search mode.

**Data structures**

7. **BST index in memory** for ISBN, title prefix and author prefix: `O(log n + k)` without a database round trip.
8. **Balanced bulk load**: the trees are built from sorted data by inserting medians first, so the height stays near
   `log2 n` (measured heights: 10 / 14 / 16 for 1,000 / 10,000 / 50,000 books). Without it, a catalogue loaded in sorted
   order would give a tree of height n (shown in `BinarySearchTreeTest`).
9. **Ids only in the trees**: no duplicated data, no stale copy counts, cheap updates when a book changes.
10. **O(1) queue and stack operations** for the waitlist and the undo history.

## 4. Costs and trade-offs

* BST build time grows with the catalogue (about 420 ms for three trees at 50,000 books); it happens once at start-up.
* Indexes cost extra storage and make inserts slightly slower; the library workload is read-heavy (searches, availability
  checks), so this trade is worthwhile.
* The in-memory index must be updated together with the database; this is done after each successful commit and rebuilt
  with `reloadMemoryState()` if needed.
* A BST is not self-balancing. For this application (bulk load + occasional inserts) that is acceptable; an AVL or
  red-black tree would remove the risk completely.

## 5. How to reproduce

```bash
mvn compile exec:java -Dexec.mainClass=com.library.Benchmark
```

The program prints the tables and rewrites `docs/benchmark-results.md`.
