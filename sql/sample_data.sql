-- Sample data used by the interactive app on first start and by the SQL tests.
-- Copy counts are consistent with the loans below (available = total - active loans).

INSERT INTO members (name, email, joined_at, max_loans) VALUES ('Layla Haddad',  'layla@example.com',  DATE '2025-09-01', 3);
INSERT INTO members (name, email, joined_at, max_loans) VALUES ('Omar Khalil',   'omar@example.com',   DATE '2025-09-15', 3);
INSERT INTO members (name, email, joined_at, max_loans) VALUES ('Noor Saleh',    'noor@example.com',   DATE '2025-10-02', 2);
INSERT INTO members (name, email, joined_at, max_loans) VALUES ('Yousef Nasser', 'yousef@example.com', DATE '2026-01-10', 5);
INSERT INTO members (name, email, joined_at, max_loans) VALUES ('Mariam Aziz',   'mariam@example.com', DATE '2026-02-20', 3);

INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780262033848', 'Introduction to Algorithms',              'Thomas H. Cormen',     2009, 3, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780134685991', 'Effective Java',                          'Joshua Bloch',         2018, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780132350884', 'Clean Code',                              'Robert C. Martin',     2008, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780078022159', 'Database System Concepts',                'Abraham Silberschatz', 2019, 2, 1);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780201633610', 'Design Patterns',                         'Erich Gamma',          1994, 1, 0);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780135957059', 'The Pragmatic Programmer',               'David Thomas',         2019, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780321573513', 'Algorithms',                              'Robert Sedgewick',     2011, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780136681557', 'Computer Networking: A Top-Down Approach', 'James F. Kurose',       2021, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9781449373320', 'Designing Data-Intensive Applications',  'Martin Kleppmann',     2017, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9781118771334', 'Data Structures and Algorithms in Java', 'Michael T. Goodrich',  2014, 2, 2);
INSERT INTO books (isbn, title, author, publication_year, total_copies, available_copies) VALUES ('9780321125217', 'Domain-Driven Design',                    'Eric Evans',           2003, 1, 1);

INSERT INTO loans (book_id, member_id, borrowed_at, due_date, returned_at, fine_cents) VALUES (1, 1, DATE '2026-11-01', DATE '2026-11-15', DATE '2026-11-10', 0);
INSERT INTO loans (book_id, member_id, borrowed_at, due_date, returned_at, fine_cents) VALUES (2, 2, DATE '2026-11-05', DATE '2026-11-19', DATE '2026-11-24', 125);
INSERT INTO loans (book_id, member_id, borrowed_at, due_date, returned_at, fine_cents) VALUES (4, 3, DATE '2026-11-10', DATE '2026-11-24', NULL, 0);
INSERT INTO loans (book_id, member_id, borrowed_at, due_date, returned_at, fine_cents) VALUES (5, 4, DATE '2026-11-20', DATE '2026-12-04', NULL, 0);
INSERT INTO loans (book_id, member_id, borrowed_at, due_date, returned_at, fine_cents) VALUES (1, 2, DATE '2026-11-22', DATE '2026-12-06', NULL, 0);

INSERT INTO reservations (book_id, member_id) VALUES (5, 1);
