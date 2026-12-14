package scheduler;

import static scheduler.Database.select;
import static scheduler.Database.selectLimited;
import static scheduler.Database.update;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Registration rules shared by the student and administrator views. */
final class Scheduler {
    record Student(String id, String firstName, String lastName) {
        @Override public String toString() {
            return lastName + ", " + firstName + " (" + id + ")";
        }
    }

    record Meeting(int days, int start, int end, String room) {
        Meeting {
            if (days < 0 || days > 31) throw new IllegalArgumentException("Choose weekdays Monday to Friday.");
            if (days == 0) {
                if (start != 0 || end != 0) throw new IllegalArgumentException("A timed meeting needs a weekday.");
            } else if (start < 0 || start >= end || end > 1440) {
                throw new IllegalArgumentException("Meeting times must satisfy 00:00 ≤ start < end ≤ 24:00.");
            }
            if (room == null || room.strip().length() > 80) {
                throw new IllegalArgumentException("The room must be at most 80 characters.");
            }
            room = room.strip();
        }

        boolean overlaps(Meeting other) {
            return (days & other.days) != 0 && start < other.end && other.start < end;
        }
    }

    private static final Meeting UNTIMED = new Meeting(0, 0, 0, "");

    record Offering(String code, String description, int seats, int credits, Meeting meeting,
                    int enrolled, int waiting) {
        Offering(String code, String description, int seats) {
            this(code, description, seats, 3, UNTIMED, 0, 0);
        }
    }
    private record Reservation(String code, Meeting meeting) {
        void checkTime(Meeting proposed) {
            if (meeting.overlaps(proposed)) {
                throw new IllegalArgumentException("Meeting conflicts with " + code + ".");
            }
        }
    }

    record Registration(String semester, String code, String status) {}
    record RosterEntry(Student student, String status) {}
    record Drop(String semester, String code, Optional<String> promotedId) {}

    record Snapshot(List<String> terms, List<String> courses, List<Student> students, String term,
                    List<Offering> offerings, Map<String, List<RosterEntry>> rosters) {
        Snapshot {
            terms = List.copyOf(terms);
            courses = List.copyOf(courses);
            students = List.copyOf(students);
            offerings = List.copyOf(offerings);
            var copy = new LinkedHashMap<String, List<RosterEntry>>();
            rosters.forEach((code, entries) -> copy.put(code, List.copyOf(entries)));
            rosters = Collections.unmodifiableMap(copy);
        }
    }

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
        addClass(semester, code, seats, 3, UNTIMED);
    }

    private static void validateDetails(int credits, Meeting meeting) {
        if (credits < 1 || credits > 12) throw new IllegalArgumentException("Credits must be between 1 and 12.");
        if (meeting == null) throw new IllegalArgumentException("Provide a meeting or an untimed class.");
    }

    void addClass(String semester, String code, int seats, int credits, Meeting meeting) throws SQLException {
        if (seats < 1) throw new IllegalArgumentException("A class needs at least one seat.");
        validateDetails(credits, meeting);
        database.transaction(db -> update(db, """
                INSERT INTO class (semester, coursecode, seats, credits, days, start_minute, end_minute, room)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, required(semester), required(code), seats, credits,
                meeting.days(), meeting.start(), meeting.end(), meeting.room()));
    }

    /** Read the catalog and selected term in one transaction, independent of class count. */
    Snapshot snapshot(String requestedTerm) throws SQLException {
        return database.transaction(db -> {
            var terms = semesters(db);
            String term = requestedTerm != null && terms.contains(requestedTerm)
                    ? requestedTerm : terms.stream().findFirst().orElse(null);
            return new Snapshot(terms, courseCodes(db), students(db), term,
                    term == null ? List.of() : classes(db, term),
                    term == null ? Map.of() : rosters(db, term));
        });
    }

    private static List<String> semesters(Connection db) throws SQLException {
        return select(db, "SELECT semester FROM semester ORDER BY semester", row -> row.getString(1));
    }

    List<String> semesters() throws SQLException {
        return database.transaction(Scheduler::semesters);
    }

    private static List<String> courseCodes(Connection db) throws SQLException {
        return select(db, "SELECT coursecode FROM course ORDER BY coursecode", row -> row.getString(1));
    }

    List<String> courseCodes() throws SQLException {
        return database.transaction(Scheduler::courseCodes);
    }

    private static Student student(ResultSet row) throws SQLException {
        return new Student(row.getString("studentid"), row.getString("firstname"), row.getString("lastname"));
    }

    private static List<Student> students(Connection db) throws SQLException {
        return select(db, """
                SELECT studentid, firstname, lastname FROM student
                ORDER BY lastname, firstname, studentid
                """, Scheduler::student);
    }

    List<Student> students() throws SQLException {
        return database.transaction(Scheduler::students);
    }

    private static final String OFFERINGS = """
            SELECT k.coursecode, c.description, k.seats, k.credits, k.days, k.start_minute, k.end_minute, k.room,
                   SUM(CASE WHEN r.status = 'scheduled' THEN 1 ELSE 0 END) AS enrolled,
                   SUM(CASE WHEN r.status = 'waitlist' THEN 1 ELSE 0 END) AS waiting
            FROM class k JOIN course c ON c.coursecode = k.coursecode
            LEFT JOIN schedule r ON r.semester = k.semester AND r.coursecode = k.coursecode
            WHERE k.semester = ?
            """;
    private static final String GROUP_OFFERINGS = """
            GROUP BY k.coursecode, c.description, k.seats, k.credits, k.days, k.start_minute, k.end_minute, k.room
            """;

    private static Meeting meeting(ResultSet row) throws SQLException {
        return new Meeting(row.getInt("days"), row.getInt("start_minute"), row.getInt("end_minute"),
                row.getString("room"));
    }

    private static Offering offering(ResultSet row) throws SQLException {
        return new Offering(row.getString("coursecode"), row.getString("description"), row.getInt("seats"),
                row.getInt("credits"), meeting(row), row.getInt("enrolled"), row.getInt("waiting"));
    }

    private static List<Offering> classes(Connection db, String semester) throws SQLException {
        return select(db, OFFERINGS + GROUP_OFFERINGS + "ORDER BY k.coursecode", Scheduler::offering, semester);
    }

    List<Offering> classes(String semester) throws SQLException {
        return database.transaction(db -> classes(db, semester));
    }

    private static Offering offering(Connection db, String semester, String code) throws SQLException {
        return select(db, OFFERINGS + "AND k.coursecode = ? " + GROUP_OFFERINGS, Scheduler::offering,
                semester, code).stream().findFirst()
                .orElseThrow(() -> new IllegalArgumentException("Class not found."));
    }

    List<Registration> schedule(String semester, String studentId) throws SQLException {
        return database.transaction(db -> select(db, """
                SELECT coursecode, status FROM schedule WHERE semester = ? AND studentid = ?
                ORDER BY coursecode
                """, row -> new Registration(semester, row.getString(1), row.getString(2)), semester, studentId));
    }

    private static final String ROSTER = """
            SELECT r.coursecode, s.studentid, s.firstname, s.lastname, r.status
            FROM student s JOIN schedule r ON s.studentid = r.studentid
            WHERE r.semester = ?
            """;

    private static RosterEntry rosterEntry(ResultSet row) throws SQLException {
        return new RosterEntry(student(row), row.getString("status"));
    }

    private static List<RosterEntry> roster(Connection db, String semester, String code) throws SQLException {
        return select(db, ROSTER + "AND r.coursecode = ? ORDER BY r.request_id",
                Scheduler::rosterEntry, semester, code);
    }

    List<RosterEntry> roster(String semester, String code) throws SQLException {
        return database.transaction(db -> roster(db, semester, code));
    }

    private static Map<String, List<RosterEntry>> rosters(Connection db, String semester) throws SQLException {
        var rows = select(db, ROSTER + "ORDER BY r.coursecode, r.request_id",
                row -> Map.entry(row.getString("coursecode"), rosterEntry(row)), semester);
        var groups = new LinkedHashMap<String, List<RosterEntry>>();
        for (var row : rows) {
            groups.computeIfAbsent(row.getKey(), key -> new ArrayList<>()).add(row.getValue());
        }
        return groups;
    }

    Map<String, List<RosterEntry>> rosters(String semester) throws SQLException {
        return database.transaction(db -> rosters(db, semester));
    }

    private static final String RESERVATIONS = """
            SELECT DISTINCT k.coursecode, k.days, k.start_minute, k.end_minute, k.room
            FROM schedule r JOIN class k ON k.semester = r.semester AND k.coursecode = r.coursecode
            WHERE r.semester = ?
            """;

    private static Reservation reservation(ResultSet row) throws SQLException {
        return new Reservation(row.getString("coursecode"), meeting(row));
    }

    void reschedule(String semester, String code, int credits, Meeting meeting) throws SQLException {
        validateDetails(credits, meeting);
        String term = required(semester), course = required(code);
        database.transaction(db -> {
            int changed = update(db, """
                    UPDATE class SET credits = ?, days = ?, start_minute = ?, end_minute = ?, room = ?
                    WHERE semester = ? AND coursecode = ?
                    """, credits, meeting.days(), meeting.start(), meeting.end(), meeting.room(), term, course);
            if (changed == 0) throw new IllegalArgumentException("Class not found.");
            // A conflicting reservation rolls back the edit. Both queues count, without exposing student details.
            if (meeting.days() != 0) {
                var others = select(db, RESERVATIONS + """
                        AND r.coursecode <> ? AND EXISTS (
                            SELECT 1 FROM schedule member
                            WHERE member.semester = r.semester AND member.coursecode = ?
                              AND member.studentid = r.studentid
                        ) ORDER BY k.coursecode
                        """, Scheduler::reservation, term, course, course);
                for (var other : others) other.checkTime(meeting);
            }
            return null;
        });
    }

    String enroll(String semester, String code, String studentId) throws SQLException {
        return database.transaction(db -> register(db, required(semester), required(code), required(studentId), false));
    }

    private static String register(Connection db, String semester, String code, String studentId,
                                   boolean swapping) throws SQLException {
        var target = offering(db, semester, code);
        // Waitlisted meetings reserve time too, so a later promotion remains conflict-free.
        var reservations = select(db, RESERVATIONS + "AND r.studentid = ? ORDER BY k.coursecode",
                Scheduler::reservation, semester, studentId);
        for (var reservation : reservations) {
            if (reservation.code().equals(code)) {
                if (swapping) throw new IllegalArgumentException("Student is already in the destination class.");
                // SQLite and Derby report duplicate keys differently. Keep the scheduler's public SQLState.
                throw new SQLIntegrityConstraintViolationException("Student is already registered.", "23505");
            }
            reservation.checkTime(target.meeting());
        }
        boolean full = target.enrolled() >= target.seats();
        if (swapping && full) throw new IllegalArgumentException("The destination class is full.");
        String status = full ? "waitlist" : "scheduled";
        update(db, """
                INSERT INTO schedule (semester, coursecode, studentid, status)
                VALUES (?, ?, ?, ?)
                """, semester, code, studentId, status);
        return status;
    }

    Drop swap(String semester, String oldCode, String newCode, String studentId) throws SQLException {
        String term = required(semester), from = required(oldCode), to = required(newCode), id = required(studentId);
        if (from.equals(to)) throw new IllegalArgumentException("Choose two different classes.");
        return database.transaction(db -> {
            // Remove the old slot first. A failed registration rolls back the drop and any promotion.
            Drop drop = withdraw(db, term, from, id, true);
            register(db, term, to, id, true);
            return drop;
        });
    }

    List<String> resize(String semester, String code, int seats) throws SQLException {
        if (seats < 1) throw new IllegalArgumentException("A class needs at least one seat.");
        return database.transaction(db -> {
            var current = offering(db, semester, code);
            if (seats < current.enrolled()) throw new IllegalArgumentException("Cannot displace enrolled students.");
            if (seats == current.seats()) return List.of();
            update(db, "UPDATE class SET seats = ? WHERE semester = ? AND coursecode = ?", seats, semester, code);
            int count = Math.min(seats - current.enrolled(), current.waiting());
            return promote(db, semester, code, count);
        });
    }

    private static List<String> promote(Connection db, String semester, String code, int count) throws SQLException {
        if (count == 0) return List.of();
        var ids = selectLimited(db, """
                SELECT studentid FROM schedule
                WHERE semester = ? AND coursecode = ? AND status = 'waitlist'
                ORDER BY request_id
                """, count, row -> row.getString(1), semester, code);
        for (String id : ids) {
            update(db, """
                    UPDATE schedule SET status = 'scheduled'
                    WHERE semester = ? AND coursecode = ? AND studentid = ?
                    """, semester, code, id);
        }
        return ids;
    }

    Drop withdraw(String semester, String code, String studentId) throws SQLException {
        return database.transaction(db -> withdraw(db, semester, code, studentId, false));
    }

    private static Drop withdraw(Connection db, String semester, String code, String studentId,
                                 boolean scheduledOnly) throws SQLException {
        String status = select(db, """
                SELECT status FROM schedule WHERE semester = ? AND coursecode = ? AND studentid = ?
                """, row -> row.getString(1), semester, code, studentId).stream()
                .findFirst().orElseThrow(() -> new IllegalArgumentException("Student is not in this class."));
        if (scheduledOnly && !status.equals("scheduled")) {
            throw new IllegalArgumentException("Only a scheduled class can be swapped.");
        }
        update(db, "DELETE FROM schedule WHERE semester = ? AND coursecode = ? AND studentid = ?",
                semester, code, studentId);
        Optional<String> promoted = status.equals("scheduled")
                ? promote(db, semester, code, 1).stream().findFirst() : Optional.empty();
        return new Drop(semester, code, promoted);
    }

    List<Drop> removeStudent(String id) throws SQLException {
        return database.transaction(db -> {
            var registrations = select(db, """
                    SELECT semester, coursecode, status FROM schedule WHERE studentid = ?
                    ORDER BY semester, coursecode
                    """, row -> new Registration(row.getString(1), row.getString(2), row.getString(3)), id);
            var drops = new ArrayList<Drop>();
            for (var registration : registrations) {
                drops.add(withdraw(db, registration.semester(), registration.code(), id, false));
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
