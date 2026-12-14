package scheduler;

import static org.junit.jupiter.api.Assertions.*;

import java.nio.file.Path;
import java.sql.SQLException;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import scheduler.Scheduler.Meeting;
import scheduler.Scheduler.Offering;

class PlanningTest {
    private static final Meeting MW = new Meeting(1 | 4, 540, 600, " North 101 ");
    private static final Meeting WED = new Meeting(4, 590, 660, "West 9");
    private static final Meeting NEXT = new Meeting(1, 600, 660, "North 101");
    private Database database;
    private Scheduler scheduler;

    Database createDatabase() throws Exception {
        return new Database("jdbc:derby:memory:" + UUID.randomUUID());
    }

    @BeforeEach void setup() throws Exception {
        database = createDatabase();
        scheduler = new Scheduler(database);
        scheduler.addSemester("Fall");
        scheduler.addSemester("Spring");
        for (String code : List.of("CS", "MATH", "ART", "HIST")) scheduler.addCourse(code, code + " course");
        for (String id : List.of("A", "B", "C", "D")) scheduler.addStudent(id, "Test", id);
        scheduler.addClass("Fall", "CS", 1, 4, MW);
    }

    @AfterEach void close() throws SQLException {
        if (database != null) database.close();
    }

    @Test void meetingsUseWeekdayMasksAndHalfOpenIntervals() {
        assertEquals("North 101", MW.room());
        assertTrue(MW.overlaps(WED));
        assertTrue(WED.overlaps(MW));
        assertTrue(MW.overlaps(new Meeting(31, 0, 1440, "")));
        assertFalse(MW.overlaps(NEXT));
        assertFalse(NEXT.overlaps(MW));
        assertFalse(MW.overlaps(new Meeting(2 | 16, 540, 600, "North 101")));
        assertFalse(MW.overlaps(new Meeting(0, 0, 0, "")));
        for (int[] m : new int[][]{{-1, 10, 20}, {32, 10, 20}, {0, 10, 20}, {1, 0, 0},
                {1, -1, 10}, {1, 20, 10}, {1, 60, 60}, {1, 1440, 1441}}) {
            assertThrows(IllegalArgumentException.class, () -> new Meeting(m[0], m[1], m[2], ""));
        }
        assertThrows(IllegalArgumentException.class, () -> new Meeting(0, 0, 0, null));
        assertThrows(IllegalArgumentException.class, () -> new Meeting(0, 0, 0, "x".repeat(81)));
        assertEquals(80, new Meeting(0, 0, 0, " " + "x".repeat(80) + " ").room().length());
    }

    @Test void classCountsAndRostersAreTermScopedAndOrdered() throws Exception {
        for (int credits : new int[]{0, 13}) {
            assertThrows(IllegalArgumentException.class, () -> scheduler.addClass("Fall", "ART", 1, credits, MW));
        }
        assertThrows(IllegalArgumentException.class, () -> scheduler.addClass("Fall", "ART", 1, 1, null));
        scheduler.addClass("Fall", "ART", 2);
        scheduler.addClass("Fall", "HIST", 6, 1, NEXT);
        scheduler.addClass("Spring", "CS", 2, 12, MW);
        for (String id : List.of("A", "D", "B")) scheduler.enroll("Fall", "CS", id);
        scheduler.enroll("Fall", "ART", "A");
        scheduler.enroll("Spring", "CS", "A");
        scheduler.enroll("Spring", "CS", "B");
        assertEquals(List.of(
                new Offering("ART", "ART course", 2, 3, new Meeting(0, 0, 0, ""), 1, 0),
                new Offering("CS", "CS course", 1, 4, MW, 1, 2),
                new Offering("HIST", "HIST course", 6, 1, NEXT, 0, 0)), scheduler.classes("Fall"));
        assertEquals(List.of(new Offering("CS", "CS course", 2, 12, MW, 2, 0)), scheduler.classes("Spring"));
        var grouped = scheduler.rosters("Fall");
        assertEquals(List.of("ART", "CS"), List.copyOf(grouped.keySet()));
        assertEquals(scheduler.roster("Fall", "CS"), grouped.get("CS"));
        assertEquals(List.of("A", "D", "B"), grouped.get("CS").stream().map(r -> r.student().id()).toList());
    }

    @Test void snapshotSelectsOneTermAndRetainsItsOriginalQueue() throws Exception {
        scheduler.addClass("Spring", "CS", 2);
        scheduler.enroll("Spring", "CS", "B");
        scheduler.enroll("Fall", "CS", "C");
        scheduler.enroll("Fall", "CS", "A");

        var fall = scheduler.snapshot("Missing");
        assertEquals("Fall", fall.term());
        assertEquals(fall, scheduler.snapshot(null));
        assertEquals(scheduler.semesters(), fall.terms());
        assertEquals(scheduler.courseCodes(), fall.courses());
        assertEquals(scheduler.students(), fall.students());
        assertEquals(scheduler.classes("Fall"), fall.offerings());
        assertEquals(scheduler.roster("Fall", "CS"), fall.rosters().get("CS"));
        var spring = scheduler.snapshot("Spring");
        assertEquals("Spring", spring.term());
        assertEquals(scheduler.classes("Spring"), spring.offerings());
        assertEquals(scheduler.rosters("Spring"), spring.rosters());

        scheduler.withdraw("Fall", "CS", "C");
        assertEquals("waitlist", fall.rosters().get("CS").get(1).status());
        assertThrows(UnsupportedOperationException.class, () -> fall.rosters().get("CS").clear());
        assertThrows(UnsupportedOperationException.class, () -> fall.rosters().clear());
    }

    @Test void snapshotWithoutTermsStillContainsCatalogAndStudents() throws Exception {
        scheduler.removeClass("Fall", "CS");
        database.transaction(db -> Database.update(db, "DELETE FROM semester"));
        var snapshot = scheduler.snapshot("Fall");
        assertNull(snapshot.term());
        assertTrue(snapshot.terms().isEmpty());
        assertTrue(snapshot.offerings().isEmpty());
        assertTrue(snapshot.rosters().isEmpty());
        assertEquals(scheduler.courseCodes(), snapshot.courses());
        assertEquals(scheduler.students(), snapshot.students());
    }

    @Test void scheduledAndWaitingRegistrationsBothReserveTime() throws Exception {
        scheduler.addClass("Fall", "MATH", 1, 3, WED);
        scheduler.addClass("Fall", "HIST", 2, 3, NEXT);
        scheduler.enroll("Fall", "CS", "A");
        assertEquals("waitlist", scheduler.enroll("Fall", "CS", "B"));
        assertThrows(IllegalArgumentException.class, () -> scheduler.enroll("Fall", "MATH", "A"));
        assertThrows(IllegalArgumentException.class, () -> scheduler.enroll("Fall", "MATH", "B"));
        scheduler.enroll("Fall", "MATH", "C");
        assertThrows(IllegalArgumentException.class, () -> scheduler.enroll("Fall", "MATH", "B"));
        for (String id : List.of("A", "B")) {
            var duplicate = assertThrows(SQLException.class, () -> scheduler.enroll("Fall", "CS", id));
            assertEquals("23505", duplicate.getSQLState());
            assertEquals("scheduled", scheduler.enroll("Fall", "HIST", id));
        }
        assertTrue(scheduler.withdraw("Fall", "CS", "B").promotedId().isEmpty());
        assertEquals("waitlist", scheduler.enroll("Fall", "MATH", "B"));
    }

    @Test void swapCanReuseOldTimeAndPromotesOnlyTheFirstWaiter() throws Exception {
        scheduler.addClass("Fall", "ART", 2, 2, MW);
        for (String id : List.of("A", "C", "B")) scheduler.enroll("Fall", "CS", id);
        assertEquals(new Scheduler.Drop("Fall", "CS", Optional.of("C")),
                scheduler.swap("Fall", "CS", "ART", "A"));
        assertEquals(List.of(new Scheduler.Registration("Fall", "ART", "scheduled")), scheduler.schedule("Fall", "A"));
        assertEquals("scheduled", scheduler.schedule("Fall", "C").get(0).status());
        assertEquals("waitlist", scheduler.schedule("Fall", "B").get(0).status());
    }

    @Test void invalidSwapsPreserveSeatAndQueuePosition() throws Exception {
        scheduler.addClass("Fall", "ART", 1);
        scheduler.addClass("Fall", "MATH", 2, 4, NEXT);
        scheduler.addClass("Fall", "HIST", 1, 3, new Meeting(1, 610, 670, ""));
        scheduler.enroll("Fall", "CS", "A");
        scheduler.enroll("Fall", "CS", "B");
        scheduler.enroll("Fall", "ART", "C");
        scheduler.enroll("Fall", "MATH", "A");
        var before = scheduler.rosters("Fall");
        // Same class, missing class, full class, duplicate registration and third-class conflict.
        for (String code : List.of("CS", "NONE", "ART", "MATH", "HIST")) {
            assertThrows(IllegalArgumentException.class, () -> scheduler.swap("Fall", "CS", code, "A"));
        }
        for (String id : List.of("B", "D")) {
            assertThrows(IllegalArgumentException.class, () -> scheduler.swap("Fall", "CS", "MATH", id));
        }
        assertEquals(before, scheduler.rosters("Fall"));
        scheduler.enroll("Fall", "ART", "A");
        assertThrows(IllegalArgumentException.class, () -> scheduler.swap("Fall", "CS", "ART", "A"));
        assertEquals("waitlist", scheduler.roster("Fall", "ART").get(1).status());
    }

    @Test void failedDestinationInsertRollsBackBothDropAndPromotion() throws Exception {
        scheduler.addClass("Fall", "ART", 1);
        scheduler.enroll("Fall", "CS", "A");
        scheduler.enroll("Fall", "CS", "B");
        var before = scheduler.rosters("Fall");
        // The old drop and promotion are legal. The destination insert would add a second scheduled row.
        database.transaction(db -> Database.update(db, "CREATE UNIQUE INDEX one_per_status ON schedule(status)"));
        assertThrows(SQLException.class, () -> scheduler.swap("Fall", "CS", "ART", "A"));
        assertEquals(before, scheduler.rosters("Fall"));
    }

    @Test void rescheduleUpdatesOneTermAndPreservesSeatsAndWaitlistOrder() throws Exception {
        scheduler.addClass("Fall", "ART", 1);
        scheduler.addClass("Spring", "ART", 2, 3, WED);
        scheduler.enroll("Spring", "ART", "A");
        scheduler.enroll("Fall", "CS", "D");
        for (String id : List.of("A", "C", "B")) scheduler.enroll("Fall", "ART", id);
        var spring = scheduler.snapshot("Spring");
        var before = scheduler.rosters("Fall");
        // Spring overlaps for A. In Fall only an unrelated student occupies the same time.
        scheduler.reschedule("Fall", "ART", 5, MW);
        assertEquals(new Offering("ART", "ART course", 1, 5, MW, 1, 2), scheduler.classes("Fall").get(0));
        assertEquals(before, scheduler.rosters("Fall"));
        assertEquals(spring, scheduler.snapshot("Spring"));
        assertEquals(Optional.of("C"), scheduler.withdraw("Fall", "ART", "A").promotedId());
    }

    @Test void rescheduleRejectsAnEnrolledConflictAndCanClearTheMeeting() throws Exception {
        scheduler.addClass("Fall", "ART", 1, 2, NEXT);
        scheduler.enroll("Fall", "CS", "A");
        scheduler.enroll("Fall", "ART", "A");
        var before = scheduler.snapshot("Fall");
        var error = assertThrows(IllegalArgumentException.class, () -> scheduler.reschedule("Fall", "ART", 6, WED));
        assertEquals("Meeting conflicts with CS.", error.getMessage());
        assertEquals(before, scheduler.snapshot("Fall"));
        var untimed = new Meeting(0, 0, 0, "Online");
        scheduler.reschedule("Fall", "ART", 6, untimed);
        assertEquals(new Offering("ART", "ART course", 1, 6, untimed, 1, 0), scheduler.classes("Fall").get(0));
    }

    @Test void sharedWaiterBlocksAConflictingEditAndRollsBackCredits() throws Exception {
        scheduler.addClass("Fall", "ART", 1);
        scheduler.enroll("Fall", "CS", "A");
        scheduler.enroll("Fall", "ART", "B");
        scheduler.enroll("Fall", "CS", "D");
        scheduler.enroll("Fall", "ART", "D");
        var before = scheduler.snapshot("Fall");
        var error = assertThrows(IllegalArgumentException.class, () -> scheduler.reschedule("Fall", "ART", 9, WED));
        assertEquals("Meeting conflicts with CS.", error.getMessage());
        assertEquals(before, scheduler.snapshot("Fall"));
        scheduler.reschedule("Fall", "ART", 9, NEXT);
        assertEquals(before.rosters(), scheduler.rosters("Fall"));
    }

    @Test void invalidEditsCannotCreateOrAlterClasses() throws Exception {
        var before = scheduler.snapshot("Fall");
        assertThrows(IllegalArgumentException.class, () -> scheduler.reschedule("Fall", "HIST", 3, WED));
        assertThrows(IllegalArgumentException.class, () -> scheduler.reschedule("Fall", "CS", 0, WED));
        assertThrows(IllegalArgumentException.class, () -> scheduler.reschedule("Fall", "CS", 13, WED));
        assertThrows(IllegalArgumentException.class, () -> scheduler.reschedule("Fall", "CS", 3, null));
        assertEquals(before, scheduler.snapshot("Fall"));
    }

    @Test void resizingPromotesInRequestOrderAndNeverEvictsAnyone() throws Exception {
        for (String id : List.of("B", "D", "C", "A")) scheduler.enroll("Fall", "CS", id);
        assertEquals(List.of("D", "C"), scheduler.resize("Fall", "CS", 3));
        assertEquals(new Offering("CS", "CS course", 3, 4, MW, 3, 1), scheduler.classes("Fall").get(0));
        assertThrows(IllegalArgumentException.class, () -> scheduler.resize("Fall", "CS", 2));
        assertThrows(IllegalArgumentException.class, () -> scheduler.resize("Fall", "CS", 0));
        assertThrows(IllegalArgumentException.class, () -> scheduler.resize("Spring", "CS", 1));
        assertTrue(scheduler.resize("Fall", "CS", 3).isEmpty());
        assertEquals(List.of("A"), scheduler.resize("Fall", "CS", 8));
        assertTrue(scheduler.resize("Fall", "CS", 4).isEmpty());
        assertEquals(new Offering("CS", "CS course", 4, 4, MW, 4, 0), scheduler.classes("Fall").get(0));
    }

    @Test void failedSecondPromotionRollsBackCapacityAndFirstPromotion() throws Exception {
        for (String id : List.of("A", "C", "B")) scheduler.enroll("Fall", "CS", id);
        // Only B already holds another seat. The test index permits C's promotion but rejects B's.
        scheduler.addClass("Fall", "HIST", 1);
        scheduler.enroll("Fall", "HIST", "B");
        database.transaction(db -> Database.update(db,
                "CREATE UNIQUE INDEX one_per_student_status ON schedule(studentid, status)"));
        var before = scheduler.rosters("Fall");
        assertThrows(SQLException.class, () -> scheduler.resize("Fall", "CS", 3));
        assertEquals(before, scheduler.rosters("Fall"));
        assertEquals(1, scheduler.classes("Fall").get(0).seats());
    }
}

class SQLitePlanningTest extends PlanningTest {
    @TempDir Path directory;

    @Override Database createDatabase() throws Exception {
        return new Database("jdbc:sqlite:" + directory.resolve("planning.sqlite"));
    }
}
