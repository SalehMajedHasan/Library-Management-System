-- =====================================================================
-- Library Management System - schema (H2 database, SQL standard syntax)
-- Relationships:
--   members 1 --- * loans * --- 1 books          (a loan links one member to one book)
--   members 1 --- * reservations * --- 1 books   (FIFO waitlist, ordered by created_at, id)
-- =====================================================================

CREATE TABLE IF NOT EXISTS members (
    member_id  INT AUTO_INCREMENT PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    email      VARCHAR(150) NOT NULL UNIQUE,
    joined_at  DATE         NOT NULL,
    max_loans  INT          NOT NULL DEFAULT 3 CHECK (max_loans > 0)
);

CREATE TABLE IF NOT EXISTS books (
    book_id           INT AUTO_INCREMENT PRIMARY KEY,
    isbn              VARCHAR(20)  NOT NULL UNIQUE,
    title             VARCHAR(200) NOT NULL,
    author            VARCHAR(120) NOT NULL,
    publication_year  INT          NOT NULL,
    total_copies      INT          NOT NULL CHECK (total_copies >= 0),
    available_copies  INT          NOT NULL,
    CONSTRAINT chk_copies CHECK (available_copies >= 0 AND available_copies <= total_copies)
);

CREATE TABLE IF NOT EXISTS loans (
    loan_id      INT AUTO_INCREMENT PRIMARY KEY,
    book_id      INT  NOT NULL,
    member_id    INT  NOT NULL,
    borrowed_at  DATE NOT NULL,
    due_date     DATE NOT NULL,
    returned_at  DATE,
    fine_cents   INT  NOT NULL DEFAULT 0 CHECK (fine_cents >= 0),
    CONSTRAINT fk_loans_book   FOREIGN KEY (book_id)   REFERENCES books(book_id),
    CONSTRAINT fk_loans_member FOREIGN KEY (member_id) REFERENCES members(member_id),
    CONSTRAINT chk_loan_dates  CHECK (due_date >= borrowed_at)
);

CREATE TABLE IF NOT EXISTS reservations (
    reservation_id  INT AUTO_INCREMENT PRIMARY KEY,
    book_id         INT       NOT NULL,
    member_id       INT       NOT NULL,
    created_at      TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP,
    CONSTRAINT fk_res_book   FOREIGN KEY (book_id)   REFERENCES books(book_id)     ON DELETE CASCADE,
    CONSTRAINT fk_res_member FOREIGN KEY (member_id) REFERENCES members(member_id) ON DELETE CASCADE,
    CONSTRAINT uq_res_book_member UNIQUE (book_id, member_id)
);

-- ---------------------------------------------------------------------
-- Indexes (isbn and email already get an index from their UNIQUE constraint)
-- ---------------------------------------------------------------------
CREATE INDEX IF NOT EXISTS idx_books_title         ON books(title);
CREATE INDEX IF NOT EXISTS idx_books_author        ON books(author);
CREATE INDEX IF NOT EXISTS idx_loans_member_active ON loans(member_id, returned_at);
CREATE INDEX IF NOT EXISTS idx_loans_book_active   ON loans(book_id, returned_at);
CREATE INDEX IF NOT EXISTS idx_loans_due_date      ON loans(due_date);
CREATE INDEX IF NOT EXISTS idx_res_book_created    ON reservations(book_id, created_at);
