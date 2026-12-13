# Course Scheduler · CS221

A Java Swing desktop application for semester planning, enrollment and waitlists.
It stores data locally in Apache Derby. A student can register for a class,
see their schedule and withdraw. An administrator can create offerings,
inspect rosters and remove classes or students.

## Run locally

Install a desktop JDK 17 or 21 and Maven 3.9+. Run these commands in the repository root.

```sh
mvn clean verify
mvn compile exec:java
```

The first launch creates an empty database in `data/scheduler/`. Subsequent
launches reuse it. Close the application before copying or backing up that
directory. The Maven build leaves it intact.

## Try the waitlist

1. In **Admin**, add a semester and a course. Select the course, set **Seats** to 1 and click **Add class**.
2. Add two students with distinct IDs. Use fictitious data for this exercise.
3. In **Student**, select the first student in the top bar and click **Enroll**.
   Select the second student and enroll again.
4. Open **Class roster**. The first student is scheduled and the second is waitlisted.
5. Select the first student and choose **Student → Withdraw**. The second
   student's status changes to scheduled automatically.

The selectors above the tabs control the active semester, class and student.
Removing a class affects only the selected semester. Removing a student
withdraws them from every semester.

## Registration rules

- The database allows one registration per student, class and semester.
- Only scheduled registrations occupy seats. Each request gets a database-generated
  sequence number so simultaneous timestamps cannot change the queue order.
- Withdrawing a scheduled student promotes the earliest waiting student.
  Leaving the waitlist does not free a seat.
- A withdrawal and its promotion commit together. If the promotion fails,
  Derby restores the original registration.

| Source | Responsibility |
| --- | --- |
| [MainFrame.java](src/main/java/scheduler/MainFrame.java) | Swing forms, selection and feedback |
| [Scheduler.java](src/main/java/scheduler/Scheduler.java) | Capacity, waitlists, rosters and removal rules |
| [Database.java](src/main/java/scheduler/Database.java) | Schema initialization, JDBC resources and transaction boundaries |
| [schema.sql](src/main/resources/schema.sql) | Constraints, relationships and queue index |
| [Tests](src/test/java/scheduler) | Derby integration tests and headless Swing interaction tests |

## Verification and scope

`mvn clean verify` runs JUnit tests against isolated in-memory and temporary disk databases and builds
the project. Tests cover queue order, duplicate enrollment, semester isolation,
rollback after a failed promotion, names containing spaces and reopening
the database after shutdown.
[GitHub Actions](.github/workflows/verify.yml) runs the same checks on pushes
and pull requests.

This is a single-user coursework application. The two views share a database
and have no access controls. Use sample records only.

The two ZIP files preserve the original NetBeans project and Derby database.
The maintained version uses embedded Derby and a fresh schema. It does not
read or migrate those archives, and no separate database server is required.
