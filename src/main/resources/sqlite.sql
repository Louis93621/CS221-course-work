CREATE TABLE semester (
    semester TEXT PRIMARY KEY CHECK (length(semester) BETWEEN 1 AND 60)
) STRICT;

CREATE TABLE course (
    coursecode TEXT PRIMARY KEY CHECK (length(coursecode) BETWEEN 1 AND 40),
    description TEXT NOT NULL CHECK (length(description) BETWEEN 1 AND 500)
) STRICT;

CREATE TABLE student (
    studentid TEXT PRIMARY KEY CHECK (length(studentid) BETWEEN 1 AND 40),
    firstname TEXT NOT NULL CHECK (length(firstname) BETWEEN 1 AND 100),
    lastname TEXT NOT NULL CHECK (length(lastname) BETWEEN 1 AND 100)
) STRICT;

CREATE TABLE class (
    semester TEXT NOT NULL REFERENCES semester(semester),
    coursecode TEXT NOT NULL REFERENCES course(coursecode),
    seats INTEGER NOT NULL CHECK (seats BETWEEN 1 AND 2147483647),
    credits INTEGER NOT NULL DEFAULT 3 CHECK (credits BETWEEN 1 AND 12),
    days INTEGER NOT NULL DEFAULT 0,
    start_minute INTEGER NOT NULL DEFAULT 0,
    end_minute INTEGER NOT NULL DEFAULT 0,
    room TEXT NOT NULL DEFAULT '' CHECK (length(room) <= 80),
    PRIMARY KEY (semester, coursecode),
    CHECK (
        (days = 0 AND start_minute = 0 AND end_minute = 0)
        OR (days BETWEEN 1 AND 31 AND start_minute >= 0
            AND start_minute < end_minute AND end_minute <= 1440)
    )
) STRICT;

CREATE TABLE schedule (
    semester TEXT NOT NULL,
    coursecode TEXT NOT NULL,
    studentid TEXT NOT NULL REFERENCES student(studentid),
    status TEXT NOT NULL CHECK (status IN ('scheduled', 'waitlist')),
    request_id INTEGER PRIMARY KEY AUTOINCREMENT,
    UNIQUE (semester, coursecode, studentid),
    FOREIGN KEY (semester, coursecode) REFERENCES class(semester, coursecode) ON DELETE CASCADE
) STRICT;

CREATE INDEX schedule_queue ON schedule (semester, coursecode, status, request_id);
CREATE INDEX schedule_student ON schedule (studentid, semester, coursecode);

PRAGMA application_id = 0x43533231;
PRAGMA user_version = 1;
