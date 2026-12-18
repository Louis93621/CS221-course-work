package scheduler;

import java.util.ArrayList;
import java.util.List;
import scheduler.Scheduler.*;

/** Project the cached semester into one student's planner without more JDBC work. */
final class Plan {
    private Plan() {}

    /**
     * One class as a student sees it. {@code line} is the position of the course code in the semester's sorted
     * list of codes, so every student sees the same livery and no two classes share one while twelve or fewer are
     * offered.
     */
    record Item(Offering course, int position, int line) {
        Item(Offering course, int position) {
            this(course, position, 0);
        }
        Style.Livery palette() {
            return Style.livery(line);
        }
        boolean registered() { return position >= 0; }
        boolean confirmed() { return position == 0; }
        boolean full() { return course.enrolled() >= course.seats(); }
        String code() { return course.code(); }
        Meeting meeting() { return course.meeting(); }
        String status() {
            if (confirmed()) return "Enrolled";
            if (registered()) return "Waitlist #" + position;
            int open = course.seats() - course.enrolled();
            return full() ? "Full" : open + " open";
        }

        @Override public String toString() {
            return code() + " · " + course.description();
        }
    }

    /** The livery index of every course code: its position in the sorted list of the semester's codes. */
    static List<String> lines(List<Offering> offerings) {
        return offerings.stream().map(Offering::code).distinct().sorted().toList();
    }

    static List<Item> items(Snapshot snapshot, Student student) {
        var lines = lines(snapshot.offerings());
        var result = new ArrayList<Item>();
        for (var course : snapshot.offerings()) {
            int position = -1, waiting = 0;
            for (var entry : snapshot.rosters().getOrDefault(course.code(), List.of())) {
                boolean enrolled = entry.status().equals("scheduled");
                if (!enrolled) waiting++;
                if (entry.student().equals(student)) {
                    position = enrolled ? 0 : waiting;
                    break;
                }
            }
            result.add(new Item(course, position, lines.indexOf(course.code())));
        }
        result.sort(java.util.Comparator.comparing(Item::registered).reversed());
        return List.copyOf(result);
    }

    static List<Registration> registrations(String term, List<Item> items) {
        return items.stream().filter(Item::registered)
                .map(i -> new Registration(term, i.code(), i.confirmed() ? "scheduled" : "waitlist"))
                .toList();
    }

    static List<Item> conflicts(List<Item> items, Item target) {
        return items.stream().filter(i -> i.registered() && !i.code().equals(target.code())
                && i.meeting().overlaps(target.meeting())).toList();
    }

    /** A stretch of one weekday (0 = Monday) where a candidate class collides with a registered one. */
    record Span(int day, int start, int end, Item with) {}

    /** Where exactly the target collides: one span per shared weekday and registered class, in day order. */
    static List<Span> overlaps(List<Item> items, Item target) {
        var result = new ArrayList<Span>();
        var slot = target.meeting();
        for (var other : conflicts(items, target)) {
            var meeting = other.meeting();
            int start = Math.max(slot.start(), meeting.start()), end = Math.min(slot.end(), meeting.end());
            if (start >= end) continue;
            for (int day = 0; day < 5; day++) {
                int bit = 1 << day;
                if ((slot.days() & bit) != 0 && (meeting.days() & bit) != 0) {
                    result.add(new Span(day, start, end, other));
                }
            }
        }
        result.sort(java.util.Comparator.comparingInt(Span::day).thenComparingInt(Span::start));
        return List.copyOf(result);
    }

    static List<Item> replacements(List<Item> items, Item current) {
        if (!current.confirmed()) return List.of();
        return items.stream().filter(i -> !i.registered() && !i.full()
                && conflicts(items, i).stream().allMatch(current::equals)).toList();
    }
}
