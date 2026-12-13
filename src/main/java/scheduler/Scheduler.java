package scheduler;

import static scheduler.Database.select;
import static scheduler.Database.update;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;

/** Registration rules shared by the student and administrator views. */
final class Scheduler {
    record Student(String id, String firstName, String lastName) {
        @Override public String toString() {
            return lastName + ", " + firstName + " (" + id + ")";
        }
    }

    record Offering(String code, String description, int seats) {}
    record Registration(String semester, String code, String status) {}
    record RosterEntry(Student student, String status) {}
    record Drop(String semester, String code, Optional<String> promotedId) {}

    private final Database database;

    Scheduler(Database database) {
        this.database = database;
    }

    private static String required(String value) {
        if (value == null || value.isBlank()) throw new IllegalArgumentException("Fill in all fields.");
        return value.strip();
    }

    void addSemester(String name) throws SQLException {
        database.transaction(db -> update(db, "INSERT INTO semester VALUES (?)", required(name)));
    }

    void addCourse(String code, String description) throws SQLException {
        database.transaction(db -> update(db, "INSERT INTO course VALUES (?, ?)",
                required(code), required(description)));
    }

    void addStudent(String id, String firstName, String lastName) throws SQLException {
        database.transaction(db -> update(db, "INSERT INTO student VALUES (?, ?, ?)",
                required(id), required(firstName), required(lastName)));
    }

    void addClass(String semester, String code, int seats) throws SQLException {
        if (seats < 1) throw new IllegalArgumentException("A class needs at least one seat.");
        database.transaction(db -> update(db, "INSERT INTO class VALUES (?, ?, ?)",
                required(semester), required(code), seats));
    }

    List<String> semesters() throws SQLException {
        return database.transaction(db -> select(db, "SELECT semester FROM semester ORDER BY semester",
                row -> row.getString(1)));
    }

    List<String> courseCodes() throws SQLException {
        return database.transaction(db -> select(db, "SELECT coursecode FROM course ORDER BY coursecode",
                row -> row.getString(1)));
    }

    private static Student student(ResultSet row) throws SQLException {
        return new Student(row.getString("studentid"), row.getString("firstname"), row.getString("lastname"));
    }

    List<Student> students() throws SQLException {
        return database.transaction(db -> select(db, """
                SELECT studentid, firstname, lastname FROM student
                ORDER BY lastname, firstname, studentid
                """, Scheduler::student));
    }

    List<Offering> classes(String semester) throws SQLException {
        return database.transaction(db -> select(db, """
                SELECT c.coursecode, c.description, k.seats
                FROM course c JOIN class k ON c.coursecode = k.coursecode
                WHERE k.semester = ? ORDER BY c.coursecode
                """, row -> new Offering(row.getString(1), row.getString(2), row.getInt(3)), semester));
    }

    List<Registration> schedule(String semester, String studentId) throws SQLException {
        return database.transaction(db -> select(db, """
                SELECT coursecode, status FROM schedule WHERE semester = ? AND studentid = ?
                ORDER BY coursecode
                """, row -> new Registration(semester, row.getString(1), row.getString(2)), semester, studentId));
    }

    private static List<RosterEntry> roster(Connection db, String semester, String code) throws SQLException {
        return select(db, """
                SELECT s.studentid, s.firstname, s.lastname, r.status
                FROM student s JOIN schedule r ON s.studentid = r.studentid
                WHERE r.semester = ? AND r.coursecode = ? ORDER BY r.request_id
                """, row -> new RosterEntry(student(row), row.getString("status")), semester, code);
    }

    List<RosterEntry> roster(String semester, String code) throws SQLException {
        return database.transaction(db -> roster(db, semester, code));
    }

    String enroll(String semester, String code, String studentId) throws SQLException {
        return database.transaction(db -> {
            int available = select(db, """
                    SELECT seats - (SELECT COUNT(*) FROM schedule
                        WHERE semester = ? AND coursecode = ? AND status = 'scheduled')
                    FROM class WHERE semester = ? AND coursecode = ?
                    """, row -> row.getInt(1), semester, code, semester, code).stream()
                    .findFirst().orElseThrow(() -> new IllegalArgumentException("Class not found."));
            String status = available > 0 ? "scheduled" : "waitlist";
            update(db, """
                    INSERT INTO schedule (semester, coursecode, studentid, status)
                    VALUES (?, ?, ?, ?)
                    """, semester, code, studentId, status);
            return status;
        });
    }

    Drop withdraw(String semester, String code, String studentId) throws SQLException {
        return database.transaction(db -> withdraw(db, semester, code, studentId));
    }

    private static Drop withdraw(Connection db, String semester, String code, String studentId) throws SQLException {
        String status = select(db, """
                SELECT status FROM schedule WHERE semester = ? AND coursecode = ? AND studentid = ?
                """, row -> row.getString(1), semester, code, studentId).stream()
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Student is not in this class."));
        update(db, "DELETE FROM schedule WHERE semester = ? AND coursecode = ? AND studentid = ?",
                semester, code, studentId);

        Optional<String> promoted = Optional.empty();
        if (status.equals("scheduled")) {
            // Database sequence order is stable even for requests in the same millisecond.
            promoted = select(db, """
                    SELECT studentid FROM schedule
                    WHERE semester = ? AND coursecode = ? AND status = 'waitlist'
                    ORDER BY request_id FETCH FIRST ROW ONLY
                    """, row -> row.getString(1), semester, code).stream().findFirst();
            if (promoted.isPresent()) {
                update(db, """
                        UPDATE schedule SET status = 'scheduled'
                        WHERE semester = ? AND coursecode = ? AND studentid = ?
                        """, semester, code, promoted.get());
            }
        }
        return new Drop(semester, code, promoted);
    }

    List<Drop> removeStudent(String id) throws SQLException {
        return database.transaction(db -> {
            var registrations = select(db, """
                    SELECT semester, coursecode, status FROM schedule WHERE studentid = ?
                    ORDER BY semester, coursecode
                    """, row -> new Registration(row.getString(1), row.getString(2), row.getString(3)), id);
            var drops = new java.util.ArrayList<Drop>();
            for (var registration : registrations) {
                drops.add(withdraw(db, registration.semester(), registration.code(), id));
            }
            if (update(db, "DELETE FROM student WHERE studentid = ?", id) == 0) {
                throw new IllegalArgumentException("Student not found.");
            }
            return drops;
        });
    }

    List<RosterEntry> removeClass(String semester, String code) throws SQLException {
        return database.transaction(db -> {
            var roster = roster(db, semester, code);
            if (update(db, "DELETE FROM class WHERE semester = ? AND coursecode = ?", semester, code) == 0) {
                throw new IllegalArgumentException("Class not found.");
            }
            return roster;
        });
    }
}
