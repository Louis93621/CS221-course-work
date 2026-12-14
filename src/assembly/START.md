# Course Builder

Install a desktop Java 17 or 21 runtime. Extract this entire distribution to a writable folder. Keep the lib directory beside course-builder.jar. Open a terminal in that folder.

## Explore a sample semester

    java -jar course-builder.jar --demo

Try searching for DS 340W and swapping it for CMPSC 221. Clear the search, select ENGL 202C and open Roster. Increase the class capacity from 3 to 5 to promote both students on the waitlist. The demo uses a fresh temporary SQLite file on every launch.

## Save a local schedule

    java -jar course-builder.jar --database data/my-semester.sqlite

In Manage, add a semester, a student and a course, then create a class. In Planner, select a course and enroll. Reopen with the same command and working directory to resume. Use one application instance per database and close it before copying your file. This local application has no account access controls. Use sample data.

## Import an older project

The original course ZIP is available separately in the source repository. From the directory containing this JAR, point the importer at the original file. The output path must be new.

    java -jar course-builder.jar --import-course-archive /path/to/CourseSchedulerDByzh5492.zip data/imported.sqlite
    java -jar course-builder.jar --database data/imported.sqlite

For a trusted, closed Derby directory from the earlier scheduler, use --import-derby instead of --import-course-archive. Never point an import at a database that is in use. Untimed classes can be edited under Roster.

Calendar exports include weekly meetings in local time for enrolled classes with known meeting times. The chosen first and last days are inclusive. Holidays are included.
