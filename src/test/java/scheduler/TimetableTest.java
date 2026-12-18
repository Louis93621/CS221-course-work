package scheduler;

import static org.junit.jupiter.api.Assertions.*;

import java.awt.Color;
import java.awt.Component;
import java.awt.Container;
import java.nio.file.Path;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import javax.swing.*;
import javax.swing.plaf.basic.BasicHTML;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

/** Behaviour of the timetable design that could break without anyone noticing on screen. */
class TimetableTest {
    @TempDir Path dir;
    private Database database;
    private Scheduler service;

    @BeforeEach void start() throws Exception {
        database = new Database("jdbc:sqlite:" + dir.resolve("demo.sqlite"));
        service = new Scheduler(database);
        Demo.load(service);
    }

    @AfterEach void stop() throws Exception { database.close(); }

    private static double luminance(Color c) {
        double[] rgb = {c.getRed() / 255d, c.getGreen() / 255d, c.getBlue() / 255d};
        for (int i = 0; i < 3; i++) {
            rgb[i] = rgb[i] <= 0.04045 ? rgb[i] / 12.92 : Math.pow((rgb[i] + 0.055) / 1.055, 2.4);
        }
        return 0.2126 * rgb[0] + 0.7152 * rgb[1] + 0.0722 * rgb[2];
    }

    private static double contrast(Color a, Color b) {
        double x = luminance(a), y = luminance(b);
        return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05);
    }

    @Test void liveriesFollowSortedCodesAndNeverRepeatWithinTwelve() throws Exception {
        var snapshot = service.snapshot(Demo.TERM);
        var codes = Plan.lines(snapshot.offerings());
        assertEquals(List.of("ART 168", "CMPSC 221", "CMPSC 360", "DS 220", "DS 340W", "ECON 102", "ENGL 202C",
                "MATH 230", "PHIL 119", "STAT 380"), codes);
        for (var student : snapshot.students()) {
            var items = Plan.items(snapshot, student);
            var seen = new HashSet<Style.Livery>();
            for (var item : items) {
                assertEquals(Style.livery(codes.indexOf(item.code())), item.palette(), item.code());
                assertTrue(seen.add(item.palette()), "Shared livery for " + item.code());
            }
        }
        assertEquals(12, Style.LIVERIES.length);
        assertEquals(12, java.util.Arrays.stream(Style.LIVERIES).map(Style.Livery::line).distinct().count());
        assertEquals(Style.LIVERIES[0], Style.livery(12));
    }

    @Test void everyLiveryAndSignalMeetsTheContrastFloor() {
        for (var livery : Style.LIVERIES) {
            assertTrue(contrast(livery.on(), livery.line()) >= 4.5, "badge text on " + livery);
            assertTrue(contrast(livery.ink(), livery.tint()) >= 4.5, "block text on " + livery);
            assertTrue(contrast(livery.line(), Style.SURFACE) >= 3, "line against the surface for " + livery);
        }
        assertTrue(contrast(Style.MUTED, Style.PAPER) >= 4.5);
        assertTrue(contrast(Style.RULE, Style.SURFACE) >= 3);
        assertTrue(contrast(Style.RULE, Style.PAPER) >= 3);
        assertTrue(contrast(Style.WHITE, Style.BLUE) >= 4.5);
        assertTrue(contrast(Style.SIGN_MUTED, Style.SIGN) >= 4.5);
        assertTrue(contrast(Style.CAUTION, Style.CAUTION_TINT) >= 3);
        for (var signal : Style.Signal.values()) {
            assertTrue(contrast(signal.ink, Style.SURFACE) >= 4.5, signal + " words");
            assertTrue(contrast(signal.ink, signal.tint) >= 4.5, signal + " words on its tint");
            assertTrue(contrast(signal.mark, Style.SURFACE) >= 3, signal + " mark");
        }
    }

    @Test void overlapSpansNameTheDayTheTimeAndTheClass() throws Exception {
        var snapshot = service.snapshot(Demo.TERM);
        var items = Plan.items(snapshot, snapshot.students().get(0));
        var candidate = items.stream().filter(i -> i.code().equals("DS 340W")).findFirst().orElseThrow();
        var spans = Plan.overlaps(items, candidate);
        assertEquals(2, spans.size());
        assertEquals(List.of(0, 2), spans.stream().map(Plan.Span::day).toList());
        for (var span : spans) {
            assertEquals(540, span.start());
            assertEquals(610, span.end());
            assertEquals("CMPSC 221", span.with().code());
        }
        var studio = items.stream().filter(i -> i.code().equals("ART 168")).findFirst().orElseThrow();
        assertTrue(Plan.overlaps(items, studio).isEmpty());
    }

    @Test void theConflictPreviewIsPaintedAndAddsNoChildren() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var app = new MainFrame(service, Runnable::run, true);
            var week = find(app, WeekGrid.class, null);
            assertEquals(10, week.getComponentCount());
            find(app, JTextField.class, "search").setText("DS 340W");
            assertEquals("DS 340W", find(app, Catalog.class, null).code());
            assertEquals(10, week.getComponentCount());
            for (var child : week.getComponents()) assertInstanceOf(JButton.class, child);
            assertEquals(1, java.util.Arrays.stream(week.getComponents()).filter(Component::isFocusable).count());
        });
    }

    @Test void exportDatesAreCheckedWhileTyping() {
        assertTrue(ExportDialog.check("2026-08-24", "2026-12-11").valid());
        assertEquals(LocalDate.of(2026, 8, 24), ExportDialog.check("2026-08-24", "2026-12-11").first());
        assertTrue(ExportDialog.check("2026-08-24", "2026-08-24").valid());
        var empty = ExportDialog.check("", " ");
        assertTrue(empty.firstError().contains("YYYY-MM-DD"));
        assertTrue(empty.lastError().contains("YYYY-MM-DD"));
        assertNotNull(ExportDialog.check("2026-8-24", "2026-12-11").firstError());
        assertNotNull(ExportDialog.check("2026-02-30", "2026-12-11").firstError());
        var reversed = ExportDialog.check("2026-12-11", "2026-08-24");
        assertNull(reversed.firstError());
        assertTrue(reversed.lastError().contains("after"));
        assertFalse(reversed.valid());
    }

    @Test void exportStartsEmptyThenRemembersTheLastDates() throws Exception {
        ExportDialog.remember(null, null);
        assertArrayEquals(new String[]{"", ""}, ExportDialog.defaults());
        var items = Plan.items(service.snapshot(Demo.TERM), service.students().get(0));
        SwingUtilities.invokeAndWait(() -> {
            var form = new ExportDialog.Form(items);
            assertEquals("", form.first.getText());
            assertEquals("", form.last.getText());
            assertFalse(form.choose.isEnabled());
            form.first.setText("2026-08-24");
            form.last.setText("2026-12-11");
            assertTrue(form.choose.isEnabled());
        });
        ExportDialog.remember("2026-08-24", "2026-12-11");
        assertArrayEquals(new String[]{"2026-08-24", "2026-12-11"}, ExportDialog.defaults());
        ExportDialog.remember(null, null);
    }

    @Test void tooltipsShowUserDataAsPlainText() throws Exception {
        String code = "<html><u>X</u>", title = "<html><b>Injected</b>";
        service.addCourse(code, title);
        service.addClass(Demo.TERM, code, 10, 3, new Scheduler.Meeting(1, 1080, 1140, "<html><i>Room</i>"));
        service.enroll(Demo.TERM, code, "S101");
        SwingUtilities.invokeAndWait(() -> {
            var app = new MainFrame(service, Runnable::run, true);
            find(app, Catalog.class, null).reveal(code);
            int checked = assertPlainTips(app);
            assertTrue(checked > 5, "tooltips checked: " + checked);
            var list = find(app, JList.class, "catalog");
            var tip = list.createToolTip();
            tip.setTipText(title);
            assertNull(tip.getClientProperty(BasicHTML.propertyKey));
        });
    }

    /** Create every tooltip in the tree as Swing would and check that none of them renders HTML. */
    private static int assertPlainTips(Component node) {
        int count = 0;
        if (node instanceof JComponent c && c.getToolTipText() != null) {
            var tip = c.createToolTip();
            tip.setTipText(c.getToolTipText());
            assertNull(tip.getClientProperty(BasicHTML.propertyKey), c.getToolTipText());
            count++;
        }
        if (node instanceof Container parent) {
            for (var child : parent.getComponents()) count += assertPlainTips(child);
        }
        return count;
    }

    @Test void namesBeyondLatinUseAFontThatCanDrawThem() throws Exception {
        String title = "Literatura polska: Łódź i Gdańsk";
        service.addStudent("S301", "Łukasz", "Wójcik");
        service.addCourse("POL 210", title);
        service.addClass(Demo.TERM, "POL 210", 20, 3, new Scheduler.Meeting(5, 1080, 1140, "Аудитория 3"));
        service.enroll(Demo.TERM, "POL 210", "S301");
        var base = Style.font(15, Style.SEMIBOLD);
        assertSame(base, Style.fit(base, "CMPSC 221 · Mon Wed 09:00–10:20 …"));
        assertDrawable(Style.fit(base, title), title);
        assertDrawable(Style.fit(Style.mono(12, Style.BOLD), "陳美雅"), "陳美雅");
        Management[] manage = new Management[1];
        SwingUtilities.invokeAndWait(() -> {
            var app = new MainFrame(service, Runnable::run, true);
            @SuppressWarnings("unchecked")
            JComboBox<Object> student = find(app, JComboBox.class, "Student");
            for (int i = 0; i < student.getItemCount(); i++) {
                if (student.getItemAt(i).toString().contains("Łukasz")) student.setSelectedIndex(i);
            }
            String name = student.getSelectedItem().toString();
            assertTrue(name.contains("Łukasz"));
            // As the combo paints its current value: the renderer, then the combo's own font.
            ListCellRenderer<Object> renderer = student.getRenderer();
            var shown = (JLabel) renderer.getListCellRendererComponent(new JList<>(), student.getSelectedItem(),
                    -1, false, false);
            shown.setFont(student.getFont());
            assertDrawable(shown.getFont(), name);
            find(app, Catalog.class, null).reveal("POL 210");
            int labels = 0;
            for (var label : all(app, JLabel.class)) {
                if (label.getText() != null && label.getText().contains("Łódź")) {
                    assertDrawable(label.getFont(), label.getText());
                    labels++;
                }
            }
            assertTrue(labels > 0);
            var first = find(app, JTextField.class, "firstName");
            first.setText("Zoë Ğül");
            manage[0] = find(app, Management.class, null);
        });
        // Fields switch fonts after the document has finished notifying its views.
        SwingUtilities.invokeAndWait(() -> {
            var first = find(manage[0], JTextField.class, "firstName");
            assertDrawable(first.getFont(), first.getText());
        });
    }

    private static void assertDrawable(java.awt.Font font, String text) {
        assertFalse(font.getFontName(java.util.Locale.ROOT).startsWith("Overpass"), "bundled subset for " + text);
        // Where the platform has a font for the script, the font in use draws every character.
        if (Style.covers(new java.awt.Font(java.awt.Font.DIALOG, java.awt.Font.PLAIN, 12), text)) {
            assertTrue(Style.covers(font, text), font + " for " + text);
        }
    }

    @Test void theNoticeLiesOverThePageWithoutMovingIt() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var app = new MainFrame(service, Runnable::run, true);
            app.setSize(1200, 760);
            layout(app);
            var planner = find(app, Planner.class, null);
            int before = SwingUtilities.convertPoint(planner, 0, 0, app).y;
            assertFalse(app.notice().isVisible());
            var field = find(app, JTextField.class, "semester");
            field.setText(Demo.TERM);
            field.postActionEvent();
            layout(app);
            assertTrue(app.notice().isVisible());
            assertTrue(app.notice().getHeight() > 0);
            assertEquals(before, SwingUtilities.convertPoint(planner, 0, 0, app).y);
            assertInstanceOf(JLayeredPane.class, app.notice().getParent());
        });
    }

    private static void layout(Component component) {
        if (component instanceof Container container) {
            container.doLayout();
            for (var child : container.getComponents()) layout(child);
        }
    }

    private static <T> List<T> all(Component node, Class<T> type) {
        var found = new java.util.ArrayList<T>();
        if (type.isInstance(node)) found.add(type.cast(node));
        if (node instanceof Container parent) {
            for (var child : parent.getComponents()) found.addAll(all(child, type));
        }
        return found;
    }

    @Test void errorsStayAsANoticeAndTheFooterKeepsTheLine() throws Exception {
        SwingUtilities.invokeAndWait(() -> {
            var app = new MainFrame(service, Runnable::run, true);
            var field = find(app, JTextField.class, "semester");
            field.setText(Demo.TERM);
            field.postActionEvent();
            assertEquals(Style.Signal.STOP, app.notice().signal());
            assertTrue(app.notice().message().contains("already exists"));
            assertTrue(find(app, JLabel.class, "feedback").getText().contains("already exists"));
            find(app, Catalog.class, null).reveal("ART 168");
            find(app, Catalog.class, null).enroll.doClick(0);
            assertEquals(Style.Signal.CLEAR, app.notice().signal());
            assertEquals("Enrolled in ART 168.", app.notice().message());
        });
    }

    private static <T> T find(Component node, Class<T> type, String name) {
        if (type.isInstance(node) && (name == null || name.equals(node.getName()))) return type.cast(node);
        if (node instanceof Container parent) {
            for (var child : parent.getComponents()) {
                var match = find(child, type, name);
                if (match != null) return match;
            }
        }
        return null;
    }
}
