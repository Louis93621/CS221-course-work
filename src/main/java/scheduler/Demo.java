package scheduler;

import java.sql.SQLException;

/** Fictional records used only in a fresh, temporary database. */
final class Demo {
    static final String TERM = "Fall 2026";

    static void load(Scheduler s) throws SQLException {
        s.addSemester(TERM);
        s.addSemester("Spring 2027");
        s.addStudent("S101", "Maya", "Chen");
        s.addStudent("S102", "Alex", "Davis");
        s.addStudent("S103", "Nora", "Kim");
        s.addStudent("S104", "Sam", "Morgan");
        s.addStudent("S105", "Avery", "Patel");
        s.addStudent("S106", "Kai", "Rivera");
        s.addStudent("S107", "June", "Wong");

        course(s, "CMPSC 221", "Object-Oriented Programming", 6, 3, 5, 540, 620, "West 204", 1, 2, 3, 7);
        course(s, "DS 220", "Data Management", 7, 3, 10, 615, 695, "North 310", 1, 3, 4);
        course(s, "ENGL 202C", "Technical Writing", 3, 3, 16, 550, 660, "Arts 116", 2, 3, 4, 5, 1);
        course(s, "MATH 230", "Calculus of Several Variables", 8, 4, 21, 735, 810, "East 102", 1, 2, 6);
        course(s, "STAT 380", "Data Science Through Statistics", 5, 3, 10, 855, 935, "Science 08", 1, 3, 4, 5);
        course(s, "ART 168", "Digital Studio", 8, 2, 5, 890, 980, "Studio 6", 2, 4);
        course(s, "CMPSC 360", "Discrete Mathematics", 8, 3, 5, 570, 650, "West 105", 4);
        course(s, "DS 340W", "Applied Data Sciences", 6, 3, 5, 535, 610, "North 301", 6);
        course(s, "ECON 102", "Microeconomics", 2, 3, 10, 480, 555, "East 220", 2, 4);
        course(s, "PHIL 119", "Ethics and Technology", 6, 3, 0, 0, 0, "Online");
        s.addClass("Spring 2027", "DS 340W", 15, 3, new Scheduler.Meeting(5, 600, 675, "North 301"));
    }

    private static void course(Scheduler s, String code, String title, int seats, int credits, int days,
                               int start, int end, String room, int... students) throws SQLException {
        s.addCourse(code, title);
        s.addClass(TERM, code, seats, credits, new Scheduler.Meeting(days, start, end, room));
        for (int id : students) s.enroll(TERM, code, "S10" + id);
    }

    private Demo() {}
}
