package scheduler;

import static org.junit.jupiter.api.Assertions.*;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class SchedulerTest {
    private Database database;
    private Scheduler scheduler;

    @BeforeEach void setup() throws Exception {
        database = new Database("jdbc:derby:memory:" + UUID.randomUUID());
        scheduler = new Scheduler(database);
        scheduler.addSemester("Fall");
        scheduler.addCourse("CS221", "Programming");
        scheduler.addClass("Fall", "CS221", 1);
        for (String id : List.of("A", "B", "C")) scheduler.addStudent(id, "Test User", "Demo Only");
    }

    @AfterEach void closeDatabase() throws SQLException {
        if (database != null) database.close();
    }

    @Test void enrollmentUsesCapacityAndArrivalOrderRatherThanNameOrId() throws Exception {
        assertEquals("scheduled", scheduler.enroll("Fall", "CS221", "A"));
        assertEquals("waitlist", scheduler.enroll("Fall", "CS221", "C"));
        assertEquals("waitlist", scheduler.enroll("Fall", "CS221", "B"));
        assertEquals("C", scheduler.withdraw("Fall", "CS221", "A").promotedId().orElseThrow());
        var roster = scheduler.roster("Fall", "CS221");
        assertEquals(List.of("C", "B"), roster.stream().map(r -> r.student().id()).toList());
        assertEquals(List.of("scheduled", "waitlist"), roster.stream().map(r -> r.status()).toList());
    }

    @Test void withdrawingFromWaitlistDoesNotFreeASeat() throws Exception {
        for (String id : List.of("A", "B", "C")) scheduler.enroll("Fall", "CS221", id);
        assertTrue(scheduler.withdraw("Fall", "CS221", "B").promotedId().isEmpty());
        assertEquals("waitlist", scheduler.schedule("Fall", "C").get(0).status());
        assertThrows(IllegalArgumentException.class, () -> scheduler.withdraw("Fall", "CS221", "B"));
    }

    @Test void duplicateEnrollmentAndInvalidInputsDoNotChangeData() throws Exception {
        scheduler.enroll("Fall", "CS221", "A");
        var duplicate = assertThrows(SQLException.class, () -> scheduler.enroll("Fall", "CS221", "A"));
        assertEquals("23505", duplicate.getSQLState());
        assertThrows(SQLException.class, () -> scheduler.enroll("Fall", "CS221", "unknown"));
        assertThrows(IllegalArgumentException.class, () -> scheduler.addStudent("D", " ", "Test"));
        assertThrows(IllegalArgumentException.class, () -> scheduler.addClass("Fall", "CS221", -1));
        assertEquals(1, scheduler.roster("Fall", "CS221").size());
    }

    @Test void removingAStudentPromotesOnePersonInEachAffectedSemester() throws Exception {
        scheduler.addSemester("Spring");
        scheduler.addClass("Spring", "CS221", 1);
        for (String term : scheduler.semesters()) {
            scheduler.enroll(term, "CS221", "A");
            scheduler.enroll(term, "CS221", "B");
        }
        assertEquals(2, scheduler.removeStudent("A").size());
        assertEquals(2, scheduler.students().size());
        for (String term : scheduler.semesters()) {
            assertEquals("scheduled", scheduler.schedule(term, "B").get(0).status());
            assertTrue(scheduler.schedule(term, "A").isEmpty());
        }
    }

    @Test void removingAClassPreservesOtherTermsAndTheCatalog() throws Exception {
        scheduler.addSemester("Spring");
        scheduler.addClass("Spring", "CS221", 3);
        scheduler.enroll("Spring", "CS221", "A");
        scheduler.enroll("Fall", "CS221", "A");
        scheduler.enroll("Fall", "CS221", "B");
        assertEquals(2, scheduler.removeClass("Fall", "CS221").size());
        assertTrue(scheduler.classes("Fall").isEmpty());
        assertTrue(scheduler.roster("Fall", "CS221").isEmpty());
        assertEquals(1, scheduler.schedule("Spring", "A").size());
        assertEquals(List.of("CS221"), scheduler.courseCodes());
    }

    @Test void failedPromotionRollsBackWithdrawal() throws Exception {
        scheduler.enroll("Fall", "CS221", "A");
        scheduler.enroll("Fall", "CS221", "B");
        // Force the second write to fail after the first student's row has been deleted.
        database.transaction(db -> Database.update(db, """
                ALTER TABLE schedule ADD CONSTRAINT block_promotion
                CHECK (studentid <> 'B' OR status <> 'scheduled')
                """));
        assertThrows(SQLException.class, () -> scheduler.withdraw("Fall", "CS221", "A"));
        assertEquals("scheduled", scheduler.schedule("Fall", "A").get(0).status());
        assertEquals("waitlist", scheduler.schedule("Fall", "B").get(0).status());
    }

    @Test void namesWithSpacesAndApostrophesRoundTrip() throws Exception {
        scheduler.addStudent("D 4", "Two Words", "O'Example");
        scheduler.enroll("Fall", "CS221", "D 4");
        var student = scheduler.roster("Fall", "CS221").get(0).student();
        assertEquals("D 4", student.id());
        assertEquals("O'Example, Two Words (D 4)", student.toString());
        assertEquals("Programming", scheduler.classes("Fall").get(0).description());
    }
}
