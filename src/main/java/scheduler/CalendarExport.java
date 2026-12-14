package scheduler;

import static java.nio.charset.StandardCharsets.UTF_8;

import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.StringJoiner;

/** RFC 5545 weekly meetings in floating local time, without student details. */
final class CalendarExport {
    private static final String[] WEEKDAYS = {"MO", "TU", "WE", "TH", "FR"};
    private static final DateTimeFormatter TIME =
            DateTimeFormatter.ofPattern("uuuuMMdd'T'HHmmss", Locale.ROOT);

    private CalendarExport() {}

    /** Supply the selected semester's offerings and a single student's registrations. */
    static String render(String semester, LocalDate first, LocalDate last,
                         List<Scheduler.Offering> offerings, List<Scheduler.Registration> registrations) {
        if (semester == null || semester.isBlank()) throw new IllegalArgumentException("Select a semester.");
        if (first == null || last == null || first.isAfter(last)
                || first.getYear() < 1 || last.getYear() > 9999) {
            throw new IllegalArgumentException("Enter a valid semester start and end date in order.");
        }
        var confirmed = new HashSet<String>();
        for (var registration : registrations) {
            if (semester.equals(registration.semester()) && "scheduled".equals(registration.status())) {
                confirmed.add(registration.code());
            }
        }

        var calendar = new StringBuilder();
        line(calendar, "BEGIN:VCALENDAR");
        line(calendar, "VERSION:2.0");
        line(calendar, "PRODID:-//CS221//Course Scheduler//EN");
        String stamp = TIME.withZone(ZoneOffset.UTC).format(Instant.now()) + "Z";
        String until = TIME.format(last.atTime(23, 59, 59));
        int events = 0;
        for (var course : offerings) {
            if (!confirmed.remove(course.code())) continue;
            var meeting = course.meeting();
            if (meeting == null || meeting.days() == 0) continue;

            // DTSTART must fall on a recurrence day, even for a partial first week.
            var days = new StringJoiner(",");
            int offset = 7;
            for (int i = 0; i < WEEKDAYS.length; i++) {
                if ((meeting.days() & (1 << i)) == 0) continue;
                days.add(WEEKDAYS[i]);
                offset = Math.min(offset, Math.floorMod(i + 1 - first.getDayOfWeek().getValue(), 7));
            }
            var date = first.plusDays(offset);
            if (date.isAfter(last)) continue;
            int lastDay = 1 << (last.getDayOfWeek().getValue() - 1);
            if ((meeting.days() & lastDay) != 0 && last.atStartOfDay().plusMinutes(meeting.end()).getYear() > 9999) {
                throw new IllegalArgumentException("Midnight end falls outside the calendar date range.");
            }
            var midnight = date.atStartOfDay();
            line(calendar, "BEGIN:VEVENT");
            line(calendar, "UID:" + uid(semester, course.code()));
            line(calendar, "DTSTAMP:" + stamp);
            line(calendar, "DTSTART:" + TIME.format(midnight.plusMinutes(meeting.start())));
            line(calendar, "DTEND:" + TIME.format(midnight.plusMinutes(meeting.end())));
            line(calendar, "RRULE:FREQ=WEEKLY;BYDAY=" + days + ";UNTIL=" + until);
            line(calendar, "SUMMARY:" + escape(course.code()));
            line(calendar, "DESCRIPTION:" + escape(course.description()));
            if (meeting.room() != null && !meeting.room().isBlank()) {
                line(calendar, "LOCATION:" + escape(meeting.room()));
            }
            line(calendar, "STATUS:CONFIRMED");
            line(calendar, "END:VEVENT");
            events++;
        }
        if (events == 0) throw new IllegalArgumentException("No scheduled meetings in this date range.");
        line(calendar, "END:VCALENDAR");
        return calendar.toString();
    }

    // A room change, revised date range or different attendee keeps the same course identity.
    private static String uid(String semester, String code) {
        String key = "CS221:" + semester.length() + ":" + semester + code;
        try {
            byte[] hash = MessageDigest.getInstance("SHA-256").digest(key.getBytes(UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException impossible) {
            throw new AssertionError(impossible);
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace(";", "\\;").replace(",", "\\,")
                .replace("\r\n", "\n").replace('\r', '\n').replace("\n", "\\n")
                .replaceAll("[\\p{Cntrl}&&[^\\t]]", "");
    }

    // Fold at 75 octets, counting the continuation space. Never split a UTF-8 sequence.
    private static void line(StringBuilder calendar, String value) {
        byte[] bytes = value.getBytes(UTF_8);
        int start = 0;
        while (start < bytes.length) {
            int end = Math.min(bytes.length, start + (start == 0 ? 75 : 74));
            while (end < bytes.length && (bytes[end] & 0xc0) == 0x80) end--;
            if (start != 0) calendar.append(' ');
            calendar.append(new String(bytes, start, end - start, UTF_8)).append("\r\n");
            start = end;
        }
    }
}
