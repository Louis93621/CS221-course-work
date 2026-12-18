# Course Builder · CS221

A desktop course planner for building a conflict-free week, swapping classes without losing a seat and managing a first-in, first-out waitlist. The app stores each local catalog in a SQLite file and runs offline. The original NetBeans project and Derby database remain in their two course archives.

![Course Builder showing an enrolled student's week as a timetable with coloured course lines, a departures-style catalog with the selected course highlighted, and a hatched, dashed Friday waitlist block](docs/planner.png)

## Run the demo

Download **course-builder-desktop** from a successful [verification run](https://github.com/Louis93621/CS221-course-work/actions/workflows/verify.yml) and extract the entire ZIP. With a desktop Java 17 or 21 runtime, run this command from the directory containing the JAR and its sibling `lib/` folder.

```sh
java -jar course-builder.jar --demo
```

No IDE, Maven installation or database server is required to run the distribution. The demo uses fictional students, ten offerings in the first semester and a temporary SQLite file. It discards changes on normal exit.

| Try this in the demo | What to look for |
| --- | --- |
| Search for **DS 340W** | A [red outline](docs/conflict.png) marks the overlapping CMPSC 221 meetings, and a dashed red block with a hatched band shows where DS 340W would sit. **Swap instead** exchanges seats in one transaction. |
| Clear search, select **ENGL 202C**, then open **Roster** | [Two people are waiting](docs/roster.png). Raise capacity from 3 to 4 to move Maya from second to first, then to 5 to enroll her. |
| Open **Planner** and choose **Fits my week** | Only unregistered classes that fit around current reservations appear. A full class can still accept a waitlist request. |
| Choose **Export calendar** | Enter inclusive dates such as 2026-08-24 and 2026-12-11 to save enrolled meetings as a recurring iCalendar file. The dates are checked as you type. |

## Start a local database

```sh
java -jar course-builder.jar --database data/my-semester.sqlite
```

Reopen the same path to resume. Launching with no arguments offers a demo or a new catalog on first use, then opens `data/course-builder.sqlite` if present. Relative paths resolve from the working directory.

1. In [Manage](docs/manage.png), add a semester, student and course. Create a class with seats, credits, meeting days, start and end times, and optionally a room. Use **Unscheduled** when dates are unknown.
2. In **Planner**, select the semester and student at the top. Search by code, title or room. A preview changes no records. Select a meeting block to reveal its course, or choose **List** to include untimed registrations.
3. In **Roster**, select a class to see enrollment and queue positions. **Edit meeting** checks the new time against every registered student's other classes before committing. **Update capacity** can promote multiple students together.

### Keyboard

On macOS use Cmd in place of Ctrl. Buttons and fields show their shortcut in a tooltip.

| Keys | Action |
| --- | --- |
| Ctrl+1, Ctrl+2, Ctrl+3 | Open **Planner**, **Roster** or **Manage** |
| Ctrl+F | Search the catalog |
| Ctrl+L | Switch the week grid and the **List** view |
| Ctrl+E | **Export calendar** |
| Tab, then arrow keys | The week grid is one stop in the tab order. Arrow keys move between its meeting blocks, Enter or Space reveals the course. |

Start with `-DcourseBuilder.reduceMotion=true` (before `-jar`) to turn off the two short transitions: the notice bar sliding in and the catalog highlight fading in.

## Registration rules

- Each course has at most one offering per semester, one shared weekday pattern, one time interval and one registration per student. Back-to-back meetings are valid. An untimed class occupies no time slot.
- Enrolled and waitlisted classes both reserve their meeting times. This prevents an automatic promotion from introducing a conflict. Only enrolled classes count toward the credit total.
- The database assigns a monotonic request ID. Withdrawing an enrolled student promotes the earliest remaining request. Leaving the queue frees no seat. Capacity cannot drop below current enrollment.
- A swap requires an open destination. Dropping the old seat, promoting its next student and registering the new class succeed or roll back together. A full or conflicting destination leaves the previous roster intact.
- Removing a class (in **Roster**) affects the selected semester. Removing the student named in the top selector (in **Manage**) affects all semesters. Both actions ask for confirmation.
- Calendar files omit waitlisted and untimed classes and contain no student names or IDs. Weekly recurrences use floating local time and include holidays. Each export creates a new file.

## Bring forward the original data

From the source repository, use the packaged JAR to convert the original database ZIP to a **new** file. Substitute the actual JAR location if it is elsewhere.

```sh
java -jar target/distribution/course-builder/course-builder.jar --import-course-archive CourseSchedulerDByzh5492.zip data/imported.sqlite
java -jar target/distribution/course-builder/course-builder.jar --database data/imported.sqlite
```

The importer verifies the exact archived ZIP by SHA-256, stages a private copy, then validates the result before publishing it. It preserves semester, class, student and registration records. The original schema had no credits or meetings. Imported offerings start at three credits with no scheduled time. Set both in **Roster → Edit meeting**. Request timestamps supply the queue order. If timestamps tie, semester, course code and student ID break ties deterministically. The original arrival order of tied timestamps cannot be recovered.

For an existing, **closed** scheduler Derby directory, use `--import-derby data/scheduler data/imported.sqlite` instead. Only trusted, self-contained stores are supported. Keep the destination outside the source. Existing targets and active Derby stores are rejected. The source and [original NetBeans ZIP](CourseSchedulerYa_NuoHsu.zip) remain unchanged. The application never imports legacy data on startup.

## Build and verify

Use Maven 3.9+ with JDK 17 or 21. The first build downloads the dependencies. Run from the repository root.

```sh
mvn clean verify
unzip -q target/course-builder-desktop.zip -d target/distribution
java -jar target/distribution/course-builder/course-builder.jar --demo
```

During development, `mvn compile exec:java -Dexec.args="--demo"` launches directly. After the build above, this renders the four README screenshots off screen from the demo data, without a display:

```sh
java -Djava.awt.headless=true -cp "target/test-classes:target/distribution/course-builder/course-builder.jar" scheduler.Screenshots docs
```

[Continuous integration](.github/workflows/verify.yml) tests Java 17 and 21, imports the pinned archive with the packaged CLI, then opens the assembled app on a virtual Linux display. The desktop download contains the JAR, its runtime libraries and a quick start. No student database is bundled.

| Component | Design |
| --- | --- |
| [Desktop](src/main/java/scheduler/Desktop.java) and [controller](src/main/java/scheduler/MainFrame.java) | Swing and FlatLaf, styled as a station timetable in [one design system](src/main/java/scheduler/Style.java). The bundled Overpass and Overpass Mono typefaces ship with their SIL Open Font License texts in [the fonts folder](src/main/resources/scheduler/fonts). A worker keeps database operations off the event thread and drains outstanding writes on close. |
| [Planner](src/main/java/scheduler/Plan.java) and [week grid](src/main/java/scheduler/WeekGrid.java) | A single consistent semester snapshot supplies catalog filters, per-student queue positions, course previews and keyboard-accessible meeting blocks. |
| [Scheduling service](src/main/java/scheduler/Scheduler.java) | Transactional registration, meeting edits, seat exchanges and capacity changes. The service rechecks every constraint when writing. |
| [Storage](src/main/java/scheduler/Database.java) and [SQLite schema](src/main/resources/sqlite.sql) | Strict tables, foreign keys, uniqueness and indexed queue lookup. The application checks file identity and schema version before use. |
| [Legacy import](src/main/java/scheduler/LegacyImport.java) | Apache Derby reads temporary copies of earlier stores. Successful imports become independent SQLite files. |
| [Tests](src/test/java/scheduler) | File-backed SQLite, legacy Derby, eight concurrent requests for one seat, deliberate write failures, restart, archive conversion, Swing interaction and RFC 5545 export. |

This is a single-user planner. The views share permissions, and the file is unencrypted. Use sample records, run one app instance per file and close it before making a backup. Capacity and conflict checks cover the local catalog only. Course prerequisites, multiple sections, travel time and institutional registration systems are outside its scope.
