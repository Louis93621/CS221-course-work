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
