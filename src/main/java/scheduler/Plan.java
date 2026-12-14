package scheduler;

import java.util.ArrayList;
import java.util.List;
import scheduler.Scheduler.*;

/** Project the cached semester into one student's planner without more JDBC work. */
final class Plan {
    private Plan() {}
    record Item(Offering course, int position) {
        Style.Palette palette() {
            return Style.PALETTE[Math.floorMod(code().hashCode(), Style.PALETTE.length)];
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
            return code() + "  ·  " + course.description();
        }
    }

    static List<Item> items(Snapshot snapshot, Student student) {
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
            result.add(new Item(course, position));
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

    static List<Item> replacements(List<Item> items, Item current) {
        if (!current.confirmed()) return List.of();
        return items.stream().filter(i -> !i.registered() && !i.full()
                && conflicts(items, i).stream().allMatch(current::equals)).toList();
    }
}
