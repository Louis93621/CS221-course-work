CREATE TABLE semester (
    semester VARCHAR(60) PRIMARY KEY
);

CREATE TABLE course (
    coursecode VARCHAR(40) PRIMARY KEY,
    description VARCHAR(500) NOT NULL
);

CREATE TABLE student (
    studentid VARCHAR(40) PRIMARY KEY,
    firstname VARCHAR(100) NOT NULL,
    lastname VARCHAR(100) NOT NULL
);

CREATE TABLE class (
    semester VARCHAR(60) REFERENCES semester,
    coursecode VARCHAR(40) REFERENCES course,
    seats INTEGER NOT NULL CHECK (seats > 0),
    PRIMARY KEY (semester, coursecode)
);

CREATE TABLE schedule (
    semester VARCHAR(60) NOT NULL,
    coursecode VARCHAR(40) NOT NULL,
    studentid VARCHAR(40) REFERENCES student,
    status VARCHAR(10) NOT NULL CHECK (status IN ('scheduled', 'waitlist')),
    request_id BIGINT GENERATED ALWAYS AS IDENTITY,
    PRIMARY KEY (semester, coursecode, studentid),
    FOREIGN KEY (semester, coursecode) REFERENCES class ON DELETE CASCADE
);

CREATE INDEX schedule_queue ON schedule (semester, coursecode, status, request_id);

-- migration: class meetings
ALTER TABLE class ADD COLUMN credits INTEGER NOT NULL DEFAULT 3;
ALTER TABLE class ADD COLUMN days INTEGER NOT NULL DEFAULT 0;
ALTER TABLE class ADD COLUMN start_minute INTEGER NOT NULL DEFAULT 0;
ALTER TABLE class ADD COLUMN end_minute INTEGER NOT NULL DEFAULT 0;
ALTER TABLE class ADD COLUMN room VARCHAR(80) NOT NULL DEFAULT '';

ALTER TABLE class ADD CONSTRAINT class_credit_range CHECK (credits BETWEEN 1 AND 12);
ALTER TABLE class ADD CONSTRAINT class_meeting_time CHECK (
    (days = 0 AND start_minute = 0 AND end_minute = 0)
    OR (days BETWEEN 1 AND 31 AND start_minute >= 0
        AND start_minute < end_minute AND end_minute <= 1440)
);
