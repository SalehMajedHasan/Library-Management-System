-- =====================================================================
-- Library Management System - SQL query set (H2 / standard SQL)
-- Run after schema.sql and sample_data.sql. Every statement in this file
-- is executed by the automated test SqlScriptsTest.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. CREATE - add records
-- ---------------------------------------------------------------------
INSERT INTO members (name, email, joined_at, max_loans)
VALUES ('Sara Odeh', 'sara@example.com', DATE '2026-11-27', 3);

INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies)
VALUES ('9780596009205', 'Head First Java', 'Kathy Sierra', 2005, 2, 2);

-- ---------------------------------------------------------------------
-- 2. UPDATE - change records
-- ---------------------------------------------------------------------
UPDATE members SET max_loans = 4 WHERE email = 'sara@example.com';

-- Buying 3 more copies: total and available grow together so the CHECK constraint holds.
UPDATE books
SET total_copies = total_copies + 3,
    available_copies = available_copies + 3
WHERE isbn = '9780596009205';

-- ---------------------------------------------------------------------
-- 3. Borrow and return as explicit transactions (all-or-nothing)
-- ---------------------------------------------------------------------
SET AUTOCOMMIT FALSE;

-- Borrow: the WHERE guard makes "check availability + take a copy" one atomic statement.
-- If this updates 0 rows, no copy was free and the loan INSERT below must not run.
UPDATE books SET available_copies = available_copies - 1
WHERE book_id = 2 AND available_copies > 0;

INSERT INTO loans (book_id, member_id, borrowed_at, due_date)
VALUES (2, 5, DATE '2026-11-27', DATE '2026-12-11');

COMMIT;

-- Return: close the loan and put the copy back.
UPDATE loans SET returned_at = DATE '2026-11-28', fine_cents = 0
WHERE book_id = 2 AND member_id = 5 AND returned_at IS NULL;

UPDATE books SET available_copies = available_copies + 1
WHERE book_id = 2 AND available_copies < total_copies;

COMMIT;
SET AUTOCOMMIT TRUE;

-- ---------------------------------------------------------------------
-- 4. DELETE - remove records (children first because of foreign keys)
-- ---------------------------------------------------------------------
DELETE FROM loans WHERE book_id = 2 AND member_id = 5;
DELETE FROM members WHERE email = 'sara@example.com';
DELETE FROM books WHERE isbn = '9780596009205';

-- ---------------------------------------------------------------------
-- 5. Searching (indexes: UNIQUE isbn, idx_books_title, idx_books_author)
-- ---------------------------------------------------------------------
-- By ISBN (unique index lookup)
SELECT * FROM books WHERE isbn = '9780132350884';

-- By title prefix (can use idx_books_title)
SELECT book_id, title, author FROM books WHERE title LIKE 'Intro%' ORDER BY title;

-- By author prefix (can use idx_books_author)
SELECT book_id, title, author FROM books WHERE author LIKE 'Robert%' ORDER BY author, title;

-- Substring search (leading wildcard: cannot use an index, full scan)
SELECT book_id, title FROM books WHERE LOWER(title) LIKE '%algorithms%' ORDER BY title;

-- Books that can be borrowed right now
SELECT book_id, title, available_copies FROM books WHERE available_copies > 0 ORDER BY title;

-- ---------------------------------------------------------------------
-- 6. Relationship queries (joins over members - loans - books)
-- ---------------------------------------------------------------------
-- Active loans with member and book details
SELECT l.loan_id, m.name AS member, b.title, l.borrowed_at, l.due_date
FROM loans l
JOIN members m ON m.member_id = l.member_id
JOIN books   b ON b.book_id   = l.book_id
WHERE l.returned_at IS NULL
ORDER BY l.due_date;

-- Overdue loans and how many days late they are
SELECT l.loan_id, m.name AS member, b.title, l.due_date,
       DATEDIFF(DAY, l.due_date, CURRENT_DATE) AS days_overdue
FROM loans l
JOIN members m ON m.member_id = l.member_id
JOIN books   b ON b.book_id   = l.book_id
WHERE l.returned_at IS NULL AND l.due_date < CURRENT_DATE
ORDER BY days_overdue DESC;

-- How many books each member currently holds (members with none included)
SELECT m.member_id, m.name, COUNT(l.loan_id) AS active_loans, m.max_loans
FROM members m
LEFT JOIN loans l ON l.member_id = m.member_id AND l.returned_at IS NULL
GROUP BY m.member_id, m.name, m.max_loans
ORDER BY active_loans DESC, m.name;

-- Members who reached their loan limit
SELECT m.name, COUNT(*) AS active_loans, m.max_loans
FROM members m
JOIN loans l ON l.member_id = m.member_id AND l.returned_at IS NULL
GROUP BY m.member_id, m.name, m.max_loans
HAVING COUNT(*) >= m.max_loans;

-- Books never borrowed (anti-join)
SELECT b.book_id, b.title
FROM books b
LEFT JOIN loans l ON l.book_id = b.book_id
WHERE l.loan_id IS NULL
ORDER BY b.title;

-- Most borrowed books
SELECT b.title, COUNT(l.loan_id) AS times_borrowed
FROM books b
JOIN loans l ON l.book_id = b.book_id
GROUP BY b.book_id, b.title
ORDER BY times_borrowed DESC, b.title
LIMIT 5;

-- Fines collected per member
SELECT m.name, SUM(l.fine_cents) / 100.0 AS total_fines
FROM members m
JOIN loans l ON l.member_id = m.member_id
GROUP BY m.member_id, m.name
HAVING SUM(l.fine_cents) > 0
ORDER BY total_fines DESC;

-- Waitlist for each book in first-come-first-served order
SELECT b.title, m.name AS waiting_member,
       ROW_NUMBER() OVER (PARTITION BY r.book_id ORDER BY r.created_at, r.reservation_id) AS position
FROM reservations r
JOIN books   b ON b.book_id   = r.book_id
JOIN members m ON m.member_id = r.member_id
ORDER BY b.title, position;

-- Consistency check: available_copies must equal total_copies minus active loans (expect 0 rows)
SELECT b.book_id, b.title, b.available_copies, b.total_copies - COUNT(l.loan_id) AS expected_available
FROM books b
LEFT JOIN loans l ON l.book_id = b.book_id AND l.returned_at IS NULL
GROUP BY b.book_id, b.title, b.available_copies, b.total_copies
HAVING b.available_copies <> b.total_copies - COUNT(l.loan_id);

-- ---------------------------------------------------------------------
-- 7. Query optimisation: inspect execution plans
-- ---------------------------------------------------------------------
-- Expect an index lookup on the UNIQUE isbn index, not a table scan.
EXPLAIN SELECT * FROM books WHERE isbn = '9780132350884';

-- Expect idx_loans_member_active to serve both the member filter and the NULL check.
EXPLAIN SELECT loan_id FROM loans WHERE member_id = 3 AND returned_at IS NULL;

-- Expect idx_loans_due_date to be used for the overdue report.
EXPLAIN SELECT loan_id FROM loans WHERE returned_at IS NULL AND due_date < DATE '2026-11-27';

-- Leading wildcard: the plan shows a full scan, which is why prefix search uses the BST/indexed LIKE.
EXPLAIN SELECT book_id FROM books WHERE LOWER(title) LIKE '%algorithms%';
