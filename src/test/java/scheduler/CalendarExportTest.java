package scheduler;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.*;

import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import org.junit.jupiter.api.Test;

class CalendarExportTest {
    private static final LocalDate TUESDAY = LocalDate.of(2026, 9, 1);
    private static final LocalDate FRIDAY = TUESDAY.plusDays(3);
    private static final Scheduler.Meeting MWF = new Scheduler.Meeting(1 | 4 | 16, 545, 595, "A17");

    private static Scheduler.Offering course(String code, String title, Scheduler.Meeting meeting) {
        return new Scheduler.Offering(code, title, 10, 3, meeting, 1, 0);
    }

    private static String export(String term, LocalDate first, LocalDate last, Scheduler.Offering course) {
        return CalendarExport.render(term, first, last, List.of(course),
                List.of(new Scheduler.Registration(term, course.code(), "scheduled")));
    }

    private static String field(String calendar, String name) {
        return calendar.replace("\r\n ", "").lines().filter(line -> line.startsWith(name + ":"))
                .findFirst().orElseThrow().substring(name.length() + 1);
    }

    @Test void firstOccurrenceMatchesWeeklyRuleAndStampIsCurrentUtc() {
        Instant before = Instant.now().minusSeconds(1);
        String calendar = export("Fall", TUESDAY, FRIDAY, course("CS221", "Programming", MWF));
        assertTrue(calendar.startsWith("BEGIN:VCALENDAR\r\nVERSION:2.0\r\n"));
        assertTrue(calendar.endsWith("END:VEVENT\r\nEND:VCALENDAR\r\n"));
        assertEquals("20260902T090500", field(calendar, "DTSTART"));
        assertEquals("20260902T095500", field(calendar, "DTEND"));
        assertEquals("FREQ=WEEKLY;BYDAY=MO,WE,FR;UNTIL=20260904T235959", field(calendar, "RRULE"));
        String stamp = field(calendar, "DTSTAMP");
        assertTrue(stamp.endsWith("Z"));
        Instant written = OffsetDateTime.parse(stamp,
                DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmssX", Locale.ROOT)).toInstant();
        assertFalse(written.isBefore(before) || written.isAfter(Instant.now()));
    }

    @Test void midnightEndRollsIntoMarchForSingleDayRangeOnLeapDay() {
        LocalDate leapDay = LocalDate.of(2028, 2, 29);
        var late = new Scheduler.Meeting(2 | 8, 1380, 1440, "Studio");
        String calendar = export("Spring", leapDay, leapDay, course("ART", "Art", late));
        assertEquals("20280229T230000", field(calendar, "DTSTART"));
        assertEquals("20280301T000000", field(calendar, "DTEND"));
        assertEquals("FREQ=WEEKLY;BYDAY=TU,TH;UNTIL=20280229T235959", field(calendar, "RRULE"));
    }

    @Test void filtersBySemesterStatusTimeAndWeekday() {
        var classes = List.of(course("CS", "Programming", MWF), course("WAIT", "Wait", MWF),
                course("OTHER", "Other term", MWF), course("MISSING", "No registration", MWF),
                course("TBA", "Independent study", new Scheduler.Meeting(0, 0, 0, "")),
                course("MON", "Monday only", new Scheduler.Meeting(1, 600, 660, "Studio")),
                course("ENG", "Reading", new Scheduler.Meeting(2, 600, 660, "")));
        var registrations = List.of(new Scheduler.Registration("Fall", "CS", "scheduled"),
                new Scheduler.Registration("Fall", "WAIT", "waitlist"),
                new Scheduler.Registration("Spring", "OTHER", "scheduled"),
                new Scheduler.Registration("Fall", "TBA", "scheduled"),
                new Scheduler.Registration("Fall", "MON", "scheduled"),
                new Scheduler.Registration("Fall", "ENG", "scheduled"));
        String calendar = CalendarExport.render("Fall", TUESDAY, FRIDAY, classes, registrations);
        assertEquals(2, calendar.lines().filter("BEGIN:VEVENT"::equals).count());
        assertEquals(List.of("SUMMARY:CS", "SUMMARY:ENG"),
                calendar.lines().filter(line -> line.startsWith("SUMMARY:")).toList());
        assertEquals(1, calendar.lines().filter(line -> line.startsWith("LOCATION:")).count());
        assertThrows(IllegalArgumentException.class, () ->
                CalendarExport.render("Fall", TUESDAY, FRIDAY, classes, registrations.subList(1, 5)));
    }

    @Test void rejectsReversedDatesAndNoMeetingInRange() {
        var cs = course("CS", "Programming", MWF);
        assertThrows(IllegalArgumentException.class, () -> export("Fall", FRIDAY, TUESDAY, cs));
        assertThrows(IllegalArgumentException.class, () ->
                export("Fall", FRIDAY.plusDays(1), FRIDAY.plusDays(2), cs));
        assertEquals("20260907T090500", field(
                export("Fall", FRIDAY.plusDays(1), FRIDAY.plusDays(3), cs), "DTSTART"));
    }

    @Test void textRoundTripsThroughUtf8FoldingWithoutPropertyInjection() {
        String title = "數學📚".repeat(22) + "\r\nEND:VEVENT\nline\rnext";
        var meeting = new Scheduler.Meeting(1 | 4, 480, 540, "A; B, C\\D");
        String calendar = export("Fall", TUESDAY, FRIDAY, course("CS;1,2", title, meeting));
        assertTrue(calendar.contains("\r\n "));
        assertFalse(calendar.replace("\r\n", "").matches("(?s).*[\\r\\n].*"));
        calendar.lines().forEach(line -> assertTrue(line.getBytes(UTF_8).length <= 75, line));
        assertEquals(1, calendar.lines().filter("END:VEVENT"::equals).count());
        assertEquals("CS\\;1\\,2", field(calendar, "SUMMARY"));
        assertEquals("A\\; B\\, C\\\\D", field(calendar, "LOCATION"));
        assertEquals("數學📚".repeat(22) + "\\nEND:VEVENT\\nline\\nnext", field(calendar, "DESCRIPTION"));
    }

    @Test void uidIsOpaqueAndDependsOnlyOnTermAndCourseCode() {
        var cs = course("CS", "Programming", MWF);
        String uid = field(export("Fall", TUESDAY, FRIDAY, cs), "UID");
        assertTrue(uid.matches("[0-9a-f]{64}"));
        assertEquals(uid, field(export("Fall", FRIDAY, FRIDAY, course("CS", "New title", MWF)), "UID"));
        assertNotEquals(uid, field(export("Spring", TUESDAY, FRIDAY, cs), "UID"));
        assertNotEquals(uid, field(export("Fall", TUESDAY, FRIDAY, course("MATH", "Math", MWF)), "UID"));
    }
}
