package scheduler;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Component;
import java.awt.Container;
import java.util.ArrayList;
import java.util.List;
import javax.swing.*;
import javax.swing.plaf.basic.BasicHTML;
import org.junit.jupiter.api.Test;

class ManagementTest {
    private record AddedClass(String course, int seats, int credits, Scheduler.Meeting meeting) {}

    private static final class Form implements Management.Listener {
        final List<String> semesters = new ArrayList<>();
        final List<List<String>> courses = new ArrayList<>(), students = new ArrayList<>();
        final List<AddedClass> classes = new ArrayList<>();
        final Management panel = new Management(this);

        @Override public void semester(String name) { semesters.add(name); }
        @Override public void course(String code, String title) { courses.add(List.of(code, title)); }
        @Override public void student(String id, String first, String last) { students.add(List.of(id, first, last)); }
        @Override public void offering(String code, int seats, int credits, Scheduler.Meeting meeting) {
            classes.add(new AddedClass(code, seats, credits, meeting));
        }

        private static Component find(Container parent, String name) {
            for (Component child : parent.getComponents()) {
                if (name.equals(child.getName()) ||
                        child instanceof JButton b && name.equals(b.getText())) return child;
                if (child instanceof Container nested) {
                    var match = find(nested, name);
                    if (match != null) return match;
                }
            }
            return null;
        }

        <T> T get(String name, Class<T> type) {
            var component = find(panel, name);
            assertNotNull(component, name);
            return type.cast(component);
        }

        JTextField input(String name) { return get(name, JTextField.class); }
        String message(String name) { return get(name, JLabel.class).getText(); }
        JButton button(String name) { return get(name, JButton.class); }
        JCheckBox check(String name) { return get(name, JCheckBox.class); }
        void set(String name, String value) { input(name).setText(value); }
        void submit() { button("Add class").doClick(0); }
    }

    @Test void recordFormsValidateIndependentlyAndPreserveInteriorSpaces() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var f = new Form();
            f.button("Add semester").doClick(0);
            assertTrue(f.semesters.isEmpty());
            assertFalse(f.message("semesterError").isBlank());
            f.set("semester", " Fall 2026 ");
            f.input("semester").postActionEvent();
            assertEquals(List.of("Fall 2026"), f.semesters);
            assertTrue(f.message("semesterError").isBlank());

            f.set("courseCode", " CS 221 ");
            f.set("courseTitle", "X".repeat(501));
            f.button("Add course").doClick(0);
            assertTrue(f.courses.isEmpty());
            assertTrue(f.message("courseError").contains("500"));
            f.set("courseTitle", " Data Structures ");
            f.button("Add course").doClick(0);
            assertEquals(List.of(List.of("CS 221", "Data Structures")), f.courses);

            f.set("studentId", " ID 7 ");
            f.set("firstName", " Mei Lin ");
            f.set("lastName", "  ");
            f.button("Add student").doClick(0);
            assertTrue(f.students.isEmpty());
            assertFalse(f.message("studentError").isBlank());
            f.set("lastName", " Chao ");
            f.button("Add student").doClick(0);
            assertEquals(List.of(List.of("ID 7", "Mei Lin", "Chao")), f.students);
        });
    }

    @Test void contextRefreshPreservesSelectionAndRequiresBothInputs() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var f = new Form();
            var add = f.button("Add class");
            var courses = f.get("course", JComboBox.class);
            assertFalse(add.isEnabled());
            f.panel.update(List.of("CS", "Art"), " ");
            assertFalse(add.isEnabled());
            f.input("room").postActionEvent();
            assertTrue(f.classes.isEmpty());
            f.panel.update(List.of("CS", "Art"), "Spring");
            assertTrue(add.isEnabled());
            f.panel.selectCourse("Art");
            f.panel.selectCourse("missing");
            f.panel.selectCourse(null);
            assertEquals("Art", courses.getSelectedItem());
            f.panel.update(List.of("Music", "CS", "Art"), "Fall");
            assertEquals("Art", courses.getSelectedItem());
            assertEquals("Fall", f.message("activeSemester"));
            f.submit();
            assertEquals("Art", f.classes.get(0).course());
            f.panel.update(List.of("Music"), "Fall");
            assertEquals("Music", courses.getSelectedItem());
            f.panel.update(List.of(), "Fall");
            assertNull(courses.getSelectedItem());
            assertFalse(add.isEnabled());
            assertFalse(courses.isEnabled());
            f.submit();
            assertEquals(1, f.classes.size());
        });
    }

    @Test void dayBitsAndStrictClockBoundsReachTheListener() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var f = new Form();
            f.panel.update(List.of("CS"), "Spring");
            f.set("seats", "1");
            f.set("credits", "12");
            f.set("start", "00:00");
            f.set("end", "24:00");
            f.set("room", " East 201 ");
            var names = List.of("Mon", "Tue", "Wed", "Thu", "Fri");
            for (var day : names) f.check(day).setSelected(false);
            f.submit();
            assertTrue(f.classes.isEmpty());
            assertFalse(f.message("classError").isBlank());
            for (int i = 0; i < names.size(); i++) {
                var day = f.check(names.get(i));
                day.setSelected(true);
                f.submit();
                assertEquals(new AddedClass("CS", 1, 12, new Scheduler.Meeting(1 << i, 0, 1440, "East 201")),
                        f.classes.get(i));
                day.setSelected(false);
            }
            f.check("Tue").setSelected(true);
            f.check("Thu").setSelected(true);
            f.set("start", "09:05");
            f.set("end", "10:59");
            f.submit();
            assertEquals(new Scheduler.Meeting(10, 545, 659, "East 201"), f.classes.get(5).meeting());
        });
    }

    @Test void invalidValuesAreRejectedWithoutDispatchOrLossOfOtherFields() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var f = new Form();
            f.panel.update(List.of("MATH"), "Summer");
            for (var pair : List.of(
                    List.of("seats", "0", "-2", "1.5", "2147483648", ""),
                    List.of("credits", "0", "13", "2x"),
                    List.of("start", "24:00", "9:00", "09:60", "09:0a", " 09:00", "10:15"),
                    List.of("end", "24:01", "25:00", "10:30:00", "08:59", "09:00"),
                    List.of("room", "x".repeat(81)))) {
                String name = pair.get(0);
                String original = f.input(name).getText();
                for (String invalid : pair.subList(1, pair.size())) {
                    f.set(name, invalid);
                    f.submit();
                    assertTrue(f.classes.isEmpty(), name + "=" + invalid);
                    assertFalse(f.message("classError").isBlank());
                }
                f.set(name, original);
            }
            f.set("credits", "1");
            f.set("room", "y".repeat(80));
            f.submit();
            assertTrue(f.message("classError").isBlank());
            assertEquals(new AddedClass("MATH", 30, 1, new Scheduler.Meeting(5, 540, 615, "y".repeat(80))),
                    f.classes.get(0));
        });
    }

    @Test void unscheduledDisablesAndIgnoresTimeInputsButRetainsRoom() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var f = new Form();
            f.panel.update(List.of("MATH"), "Summer");
            f.set("start", "invalid");
            f.set("room", " Online ");
            f.check("unscheduled").doClick(0);
            assertFalse(f.check("Mon").isEnabled());
            assertFalse(f.input("start").isEnabled());
            assertFalse(f.input("end").isEnabled());
            f.submit();
            assertEquals(new Scheduler.Meeting(0, 0, 0, "Online"), f.classes.get(0).meeting());
            f.check("unscheduled").doClick(0);
            assertTrue(f.input("start").isEnabled());
            assertTrue(f.check("Mon").isEnabled());
            f.submit();
            assertEquals(1, f.classes.size());
        });
    }

    @Test void semesterAndCourseCodesRenderAsPlainText() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var f = new Form();
            String literal = "<html><b>Math</b></html>";
            f.panel.update(List.of(literal), literal);
            JLabel semester = f.get("activeSemester", JLabel.class);
            assertEquals(literal, semester.getText());
            assertNull(semester.getClientProperty(BasicHTML.propertyKey));
            var renderer = (DefaultListCellRenderer) f.get("course", JComboBox.class).getRenderer();
            renderer.getListCellRendererComponent(new JList<>(), literal, 0, false, false);
            assertEquals(literal, renderer.getText());
            assertNull(renderer.getClientProperty(BasicHTML.propertyKey));
        });
    }

    @Test void editingOnlyMeetingDetailsRetainsValuesAndValidatesBeforeClosing() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var existing = new Scheduler.Meeting(18, 830, 1440, "Studio B");
            var course = new Scheduler.Offering("Lab", "Science", 25, 4, existing, 0, 0);
            var saved = new ArrayList<Scheduler.Meeting>();
            var pane = Management.editPane(course, (credits, meeting) -> {
                assertEquals(5, credits);
                saved.add(meeting);
            });
            assertNull(Form.find(pane, "course"));
            assertNull(Form.find(pane, "seats"));
            assertTrue(((JCheckBox) Form.find(pane, "Tue")).isSelected());
            assertTrue(((JCheckBox) Form.find(pane, "Fri")).isSelected());
            assertFalse(((JCheckBox) Form.find(pane, "Mon")).isSelected());
            var credits = (JTextField) Form.find(pane, "credits");
            var from = (JTextField) Form.find(pane, "start");
            var to = (JTextField) Form.find(pane, "end");
            var error = (JLabel) Form.find(pane, "classError");
            var ok = (JButton) Form.find(pane, "OK");
            assertEquals("4", credits.getText());
            assertEquals("13:50", from.getText());
            assertEquals("24:00", to.getText());
            credits.setText("13");
            ok.doClick(0);
            assertFalse(error.getText().isBlank());
            assertSame(JOptionPane.UNINITIALIZED_VALUE, pane.getValue());
            credits.setText("5");
            to.setText("09:00");
            ok.doClick(0);
            assertTrue(error.getText().contains("after"));
            assertSame(JOptionPane.UNINITIALIZED_VALUE, pane.getValue());
            assertTrue(saved.isEmpty());
            to.setText("24:00");
            ok.doClick(0);
            ok.doClick(0);
            assertEquals(List.of(existing), saved);
            assertEquals(JOptionPane.OK_OPTION, pane.getValue());
        });
    }

    @Test void legacyUntimedClassCanBeCancelledOrGivenAWeekday() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var course = new Scheduler.Offering("Math", "Analysis", 10);
            var cancelled = Management.editPane(course, (credits, meeting) -> fail("Unexpected save"));
            ((JButton) Form.find(cancelled, "Cancel")).doClick(0);
            assertEquals(JOptionPane.CANCEL_OPTION, cancelled.getValue());
            var saved = new ArrayList<Scheduler.Meeting>();
            var pane = Management.editPane(course, (credits, meeting) -> saved.add(meeting));
            var untimed = (JCheckBox) Form.find(pane, "unscheduled");
            assertTrue(untimed.isSelected());
            assertFalse(Form.find(pane, "start").isEnabled());
            untimed.doClick(0);
            assertTrue(Form.find(pane, "start").isEnabled());
            ((JCheckBox) Form.find(pane, "Thu")).doClick(0);
            ((JTextField) Form.find(pane, "room")).postActionEvent();
            assertEquals(List.of(new Scheduler.Meeting(8, 540, 615, "")), saved);
        });
    }
}
