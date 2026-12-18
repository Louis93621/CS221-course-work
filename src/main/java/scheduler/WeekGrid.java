package scheduler;

import static scheduler.Style.*;

import java.awt.*;
import java.awt.event.ActionEvent;
import java.awt.event.FocusAdapter;
import java.awt.event.FocusEvent;
import java.awt.event.KeyEvent;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import scheduler.Plan.Item;

/**
 * A five-column line diagram of the week. Each meeting is a Swing button and the only kind of child component.
 * The conflict preview (ghost block and overlap hatching) is painted, never added. The grid is one stop in the
 * focus order; arrow keys move between its blocks.
 */
final class WeekGrid extends JPanel implements Scrollable {
    private static final int LEFT = 64, TOP = 44, BOTTOM = 12, HOUR = 48;
    private static final String[] NAMES = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday"};
    private int first, last;
    private final Consumer<Item> select;
    private Item ghost;
    private List<Plan.Span> spans = List.of();
    private final List<Block> order = new ArrayList<>();

    WeekGrid(Consumer<Item> select) {
        super(null);
        this.select = select;
        setBackground(SURFACE);
        getAccessibleContext().setAccessibleName("Weekly schedule, Monday through Friday");
        getAccessibleContext().setAccessibleDescription("Use the arrow keys to move between classes.");
        bind("UP", KeyEvent.VK_UP, b -> step(b, 0, -1));
        bind("DOWN", KeyEvent.VK_DOWN, b -> step(b, 0, 1));
        bind("LEFT", KeyEvent.VK_LEFT, b -> step(b, -1, 0));
        bind("RIGHT", KeyEvent.VK_RIGHT, b -> step(b, 1, 0));
        bind("HOME", KeyEvent.VK_HOME, b -> focus(order.isEmpty() ? null : order.get(0)));
        bind("END", KeyEvent.VK_END, b -> focus(order.isEmpty() ? null : order.get(order.size() - 1)));
    }

    private void bind(String name, int key, Consumer<Block> action) {
        getInputMap(WHEN_ANCESTOR_OF_FOCUSED_COMPONENT).put(KeyStroke.getKeyStroke(key, 0), name);
        getActionMap().put(name, new AbstractAction() {
            @Override public void actionPerformed(ActionEvent e) {
                for (var block : order) if (block.hasFocus()) action.accept(block);
            }
        });
    }

    void display(List<Item> items, Item current) {
        removeAll();
        order.clear();
        first = 8;
        last = 17;
        var conflicts = current == null ? List.<Item>of() : Plan.conflicts(items, current);
        boolean canPreview = current != null && !current.registered() && conflicts.isEmpty();
        for (var item : items) {
            if (!item.registered() && !(canPreview && item.equals(current))) continue;
            var meeting = item.meeting();
            if (meeting.days() == 0) continue;
            extend(meeting);
            for (int day = 0; day < 5; day++) {
                if ((meeting.days() & (1 << day)) != 0) add(new Block(item, day, item.equals(current), conflicts.contains(item)));
            }
        }
        boolean clash = current != null && !current.registered() && !conflicts.isEmpty() && current.meeting().days() != 0;
        ghost = clash ? current : null;
        spans = clash ? Plan.overlaps(items, current) : List.of();
        if (clash) extend(current.meeting());

        // One focus stop: the selected class if it is on the grid, otherwise the first in reading order.
        for (var child : getComponents()) order.add((Block) child);
        order.sort(Comparator.comparingInt((Block b) -> b.day).thenComparingInt(b -> b.item.meeting().start()));
        Block entry = order.stream().filter(b -> b.current).findFirst().orElse(order.isEmpty() ? null : order.get(0));
        for (var block : order) block.setFocusable(block == entry);

        setPreferredSize(new Dimension(440, TOP + BOTTOM + (last - first) * HOUR));
        revalidate();
        repaint();
    }

    private void extend(Scheduler.Meeting meeting) {
        first = Math.min(first, meeting.start() / 60);
        last = Math.max(last, (meeting.end() + 59) / 60);
    }

    private void focus(Block target) {
        if (target == null) return;
        target.setFocusable(true);
        target.requestFocusInWindow();
        target.scrollRectToVisible(new Rectangle(0, 0, target.getWidth(), target.getHeight()));
    }

    private void step(Block from, int days, int steps) {
        int index = order.indexOf(from);
        Block target = null;
        if (steps != 0) {
            int next = index + steps;
            if (next >= 0 && next < order.size()) target = order.get(next);
        } else {
            int start = from.item.meeting().start();
            for (int day = from.day + days; day >= 0 && day < 5 && target == null; day += days) {
                int d = day;
                target = order.stream().filter(b -> b.day == d)
                        .min(Comparator.comparingInt(b -> Math.abs(b.item.meeting().start() - start))).orElse(null);
            }
        }
        focus(target);
    }

    private int x(int day) { return LEFT + (getWidth() - LEFT) * day / 5; }
    private int y(int minute) {
        double hours = (minute / 60d - first) / (last - first);
        return TOP + (int) Math.round(hours * (getHeight() - TOP - BOTTOM));
    }

    private boolean ghostOn(int day) {
        return ghost != null && (ghost.meeting().days() & (1 << day)) != 0;
    }

    /** Blocks the ghost collides with on a day share the column with it. */
    private boolean shares(Block block) {
        return ghostOn(block.day) && block.item.meeting().start() < ghost.meeting().end()
                && ghost.meeting().start() < block.item.meeting().end();
    }

    private static final int GAP = 4, BAR = 16;
    /** The smallest code size used when a column is shared. Codes are never broken across lines. */
    private static final float SHARED = 11f;

    /**
     * How a day column is shared between the ghost and the blocks it collides with: side by side when every code
     * fits on one line at a readable size, otherwise the candidate becomes a hatched bar along the column's right
     * edge, so the existing class keeps its full code and times.
     */
    private record Share(int blockWidth, int ghostLeft, int ghostWidth, boolean bar) {}

    private Share share(int day) {
        int left = x(day) + 5, full = x(day + 1) - x(day) - 9;
        int blockNeed = 0;
        for (var block : order) {
            if (block.day == day && shares(block)) {
                blockNeed = Math.max(blockNeed, width(mono(SHARED, BOLD), block.item.code()) + 15);
            }
        }
        int ghostNeed = width(mono(SHARED, BOLD), ghost.code()) + 13;
        if (blockNeed == 0) return new Share(full, left, full, false);
        if (blockNeed + GAP + ghostNeed <= full) {
            int ghostWidth = Math.max(ghostNeed, (full - GAP) * ghostNeed / (ghostNeed + blockNeed));
            int blockWidth = full - GAP - ghostWidth;
            return new Share(blockWidth, left + blockWidth + GAP, ghostWidth, false);
        }
        int blockWidth = full - BAR - 3;
        return new Share(blockWidth, left + blockWidth + 3, BAR, true);
    }

    /** Measured as painted: antialiased, with fractional metrics. */
    private static final java.awt.font.FontRenderContext PAINTED = new java.awt.font.FontRenderContext(null, true, true);

    private int width(Font font, String value) {
        return (int) Math.ceil(fit(font, value).getStringBounds(value, PAINTED).getWidth());
    }

    private boolean fits(Font font, String value, int space) {
        return width(font, value) <= space;
    }

    /** The largest of the given mono sizes at which the code fits on one line, or the smallest. */
    private Font codeFont(String code, int space, float... sizes) {
        for (float size : sizes) if (fits(mono(size, BOLD), code, space)) return mono(size, BOLD);
        return mono(sizes[sizes.length - 1], BOLD);
    }

    /** The meeting time on one line, or start over end, as a timetable stacks arrival and departure. */
    private List<String> times(Scheduler.Meeting slot, Font font, int space) {
        String span = span(slot);
        if (fits(font, span, space)) return List.of(span);
        return List.of(time(slot.start()) + "–", time(slot.end()));
    }

    @Override public void doLayout() {
        for (var child : getComponents()) {
            Block block = (Block) child;
            var slot = block.item.meeting();
            int h = y(slot.end()) - y(slot.start());
            int inset = h > 16 ? 2 : 0;
            int d = block.day;
            int width = shares(block) ? share(d).blockWidth() : x(d + 1) - x(d) - 9;
            block.setBounds(x(d) + 5, y(slot.start()) + inset, width, Math.max(1, h - inset * 2));
        }
    }
    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        var g = graphics(graphics);
        int w = getWidth(), h = getHeight();
        // Header band with the day names, closed by a heavy rule as in a printed timetable.
        g.setColor(PAPER);
        g.fillRect(0, 0, w, TOP);
        g.setColor(INK);
        g.fillRect(0, TOP - 2, w, 2);
        boolean narrow = x(1) - x(0) < 118;
        g.setFont(caps(12, EXTRABOLD));
        for (int i = 0; i < 5; i++) {
            String day = (narrow ? DAYS[i] : NAMES[i]).toUpperCase(java.util.Locale.ROOT);
            g.setColor(INK);
            g.drawString(day, x(i) + 10, 28);
            if (i > 0) {
                g.setColor(HAIRLINE);
                g.fillRect(x(i), 8, 1, TOP - 10);
            }
        }
        g.setColor(MUTED);
        g.setFont(caps(10, BOLD));
        g.drawString("TIME", 12, 28);

        // Hour lines are hairlines; half hours are dotted. The axis is set in mono so the times align.
        g.setFont(mono(12, SEMIBOLD));
        var dotted = new BasicStroke(1f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{1.5f, 3f}, 0);
        for (int hour = first; hour <= last; hour++) {
            int top = y(hour * 60);
            g.setColor(HAIRLINE);
            g.fillRect(LEFT - 6, top, w - LEFT + 6, 1);
            if (hour < last) {
                int half = y(hour * 60 + 30);
                g.setStroke(dotted);
                g.setColor(HAIRLINE);
                g.drawLine(LEFT, half, w, half);
            }
            if (hour > first || top > TOP + 4) {
                g.setColor(MUTED);
                g.drawString(time(hour * 60), 10, top + 4);
            } else {
                g.setColor(MUTED);
                g.drawString(time(hour * 60), 10, top + 14);
            }
        }
        g.setStroke(new BasicStroke(1f));
        g.setColor(RULE);
        g.fillRect(LEFT, TOP, 1, h - TOP - BOTTOM);
        for (int i = 1; i < 5; i++) {
            g.setColor(HAIRLINE);
            g.fillRect(x(i), TOP, 1, h - TOP - BOTTOM);
        }
        if (getComponentCount() == 0 && ghost == null) {
            g.setFont(font(14, SEMIBOLD));
            g.setColor(MUTED);
            String note = "Nothing scheduled yet. Select a course in the catalog to preview it here.";
            var fm = g.getFontMetrics();
            g.drawString(note, LEFT + (w - LEFT - fm.stringWidth(note)) / 2, TOP + (h - TOP) / 2);
        }
        g.dispose();
    }

    @Override protected void paintChildren(Graphics graphics) {
        super.paintChildren(graphics);
        if (ghost == null) return;
        var g = graphics(graphics);
        var slot = ghost.meeting();
        for (int day = 0; day < 5; day++) {
            if (!ghostOn(day)) continue;
            var share = share(day);
            int left = share.ghostLeft(), width = share.ghostWidth();
            int top = y(slot.start()) + 2, bottom = y(slot.end()) - 2;
            var box = new RoundRectangle2D.Float(left, top, width, bottom - top, 5, 5);
            g.setColor(SURFACE);
            g.fill(box);
            // Hatch the stretch of time that collides.
            for (var span : spans) {
                if (span.day() != day) continue;
                int y0 = Math.max(top, y(span.start())), y1 = Math.min(bottom, y(span.end()));
                var band = new Rectangle2D.Float(left, y0, width, y1 - y0);
                g.setColor(STOP_TINT);
                g.fill(band);
                hatch(g, band, STOP_HATCH, 7, 1.5f);
            }
            g.setColor(STOP);
            g.setStroke(new BasicStroke(2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 1f, new float[]{6f, 3f}, 0));
            g.draw(new RoundRectangle2D.Float(left + 1, top + 1, width - 2, bottom - top - 2, 5, 5));
            if (share.bar()) {
                sideways(g, ghost.code(), left + width / 2, top, bottom);
                continue;
            }

            // The candidate's code on one line, then its time, each on a paper plate over the hatching.
            int tx = left + 7, space = width - 11;
            g.setFont(codeFont(ghost.code(), space, 12.5f, 12, 11.5f, SHARED, 10.5f));
            int baseline = top + 17;
            if (baseline <= bottom - 4) plate(g, ghost.code(), tx, baseline, space, INK, SURFACE);
            var timeFont = mono(width < 112 ? 11 : 12, SEMIBOLD);
            g.setFont(timeFont);
            for (var line : times(slot, timeFont, space)) {
                baseline += 14;
                if (baseline > bottom - 4) break;
                plate(g, line, tx, baseline, space, STOP, SURFACE);
                baseline += 1;
            }
        }
        g.dispose();
    }

    /** The code written up the bar, read from the bottom, when the bar is tall enough for it. */
    private void sideways(Graphics2D g, String code, int centre, int top, int bottom) {
        var font = fit(mono(10.5f, BOLD), code);
        var fm = g.getFontMetrics(font);
        int length = fm.stringWidth(code);
        if (length + 10 > bottom - top) return;
        var transform = g.getTransform();
        g.rotate(-Math.PI / 2);
        // After the quarter turn, x runs up the screen and y runs to the right.
        float x = -(bottom - 5), y = centre + (fm.getAscent() - fm.getDescent()) / 2f;
        g.setFont(font);
        g.setColor(SURFACE);
        g.fill(new Rectangle2D.Float(x - 2, y - fm.getAscent() + 1, length + 4, fm.getAscent() + 2));
        g.setColor(INK);
        g.drawString(code, x, y);
        g.setTransform(transform);
    }

    /** The traveller's highlighter stroke behind the selected class's code. */
    private static void mark(Graphics2D g, String value, int x, int y, int width) {
        var fm = g.getFontMetrics(fit(g.getFont(), value));
        int w = Math.min(width, fm.stringWidth(value));
        g.setColor(HIGHLIGHT);
        g.fillRect(x - 3, y - fm.getAscent() + 1, w + 6, fm.getAscent() + 3);
    }

    /** Text on a small plate of paper so it stays readable over hatching. */
    private static void plate(Graphics2D g, String value, int x, int y, int width, Color color, Color paper) {
        var fm = g.getFontMetrics(fit(g.getFont(), value));
        int w = Math.min(width, fm.stringWidth(value)) + 6;
        g.setColor(paper);
        g.fillRect(x - 3, y - fm.getAscent() + 1, w, fm.getAscent() + 2);
        g.setColor(color);
        text(g, value, x, y, width);
    }

    private final class Block extends JButton {
        final Item item;
        final int day;
        final boolean current, conflict;

        Block(Item item, int day, boolean current, boolean conflict) {
            this.item = item;
            this.day = day;
            this.current = current;
            this.conflict = conflict;
            setOpaque(false);
            setContentAreaFilled(false);
            setBorder(null);
            setFocusPainted(false);
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            var meeting = item.meeting();
            String status = item.registered() ? item.status() : "Preview, not registered";
            String info = item.code() + " · " + item.course().description() + " · " + NAMES[day] + " "
                    + span(meeting) + (meeting.room().isBlank() ? "" : " · " + meeting.room()) + " · " + status
                    + (conflict ? " · overlaps the selected course" : "");
            getAccessibleContext().setAccessibleName(info);
            setToolTipText(info);
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0), "pressed");
            getInputMap(WHEN_FOCUSED).put(KeyStroke.getKeyStroke(KeyEvent.VK_ENTER, 0, true), "released");
            addActionListener(e -> select.accept(item));
            addFocusListener(new FocusAdapter() {
                @Override public void focusGained(FocusEvent e) {
                    for (var other : order) if (other != Block.this) other.setFocusable(false);
                    repaint();
                }
                @Override public void focusLost(FocusEvent e) { repaint(); }
            });
        }

        /** The tooltip carries the course title and room, which are user data: never HTML. */
        @Override public JToolTip createToolTip() { return tip(this); }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            var livery = item.palette();
            var slot = item.meeting();
            int w = getWidth(), h = getHeight();
            boolean waitlisted = item.registered() && !item.confirmed();
            boolean preview = !item.registered();
            var box = new RoundRectangle2D.Float(0.5f, 0.5f, w - 1, h - 1, 5, 5);

            // Fill: livery tint for enrolled, hatched amber for a waitlist seat, plain paper for a preview.
            g.setColor(preview ? SURFACE : waitlisted ? CAUTION_TINT : livery.tint());
            g.fill(box);
            if (waitlisted) hatch(g, box, CAUTION_HATCH, 8, 1.2f);

            // The livery track on the left edge; broken for anything that is not a confirmed seat.
            g.setColor(livery.line());
            var clip = g.getClip();
            g.clip(box);
            if (item.confirmed()) {
                g.fillRect(0, 0, 5, h);
            } else {
                for (int y = 0; y < h; y += 9) g.fillRect(0, y, 5, 6);
            }
            g.setClip(clip);

            // Outline: dashed amber for waitlist, dashed blue for preview, red for a conflict, ink when selected.
            if (waitlisted || preview) {
                g.setColor(preview ? BLUE : CAUTION);
                g.setStroke(new BasicStroke(1.6f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 2f, new float[]{5, 3}, 0));
                g.draw(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 5, 5));
            }
            if (current && !preview) {
                g.setColor(INK);
                g.setStroke(new BasicStroke(2f));
                g.draw(new RoundRectangle2D.Float(1, 1, w - 2, h - 2, 5, 5));
            }
            if (conflict) {
                g.setColor(STOP);
                g.setStroke(new BasicStroke(2.5f));
                g.draw(new RoundRectangle2D.Float(1.25f, 1.25f, w - 2.5f, h - 2.5f, 5, 5));
            }
            if (hasFocus()) {
                g.setColor(BLUE);
                g.setStroke(new BasicStroke(2f));
                g.draw(new RoundRectangle2D.Float(3, 3, w - 6, h - 6, 4, 4));
            } else if (getModel().isRollover()) {
                g.setColor(livery.line());
                g.fillRect(5, 0, 2, h);
            }

            Color ink = preview || waitlisted ? INK : livery.ink();
            // Text over the amber hatching sits on a plate of the tint, so no stripe runs through the letters.
            Color paper = waitlisted ? CAUTION_TINT : null;
            int left = w < 100 ? 10 : 13;
            int space = w - left - 4;
            String code = item.code();
            var codeFont = w < 112 ? codeFont(code, space, 11.5f, SHARED, 10.5f)
                    : codeFont(code, space, 13, 12, 11.5f, SHARED, 10.5f);
            var timeFont = mono(w < 112 ? 11 : 12, REGULAR);
            if (!fits(timeFont, span(slot), space) && fits(mono(10.5f, REGULAR), span(slot), space)) {
                timeFont = mono(10.5f, REGULAR);
            }
            var times = times(slot, timeFont, space);
            String mark = waitlisted ? "#" + item.position() : null;
            var tagFont = font(w < 112 ? 11.5f : 12.5f, BOLD);
            String tag = waitlisted ? (fits(tagFont, item.status(), space) ? item.status() : mark)
                    : preview ? "Preview" : null;
            Color tagColor = waitlisted ? CAUTION_INK : BLUE;
            int capacity = (h - 6) / 15;

            if (capacity >= 1 + times.size()) {
                // The code on one line, the time (on two lines when narrow), then the queue position or the room.
                g.setFont(codeFont);
                int used = draw(g, code, left, 17, space, ink, paper);
                boolean tagLine = capacity >= 2 + times.size();
                if (!tagLine && mark != null && fits(font(11.5f, BOLD), mark, space - used - 6)) {
                    g.setFont(font(11.5f, BOLD));
                    draw(g, mark, left + used + 6, 17, space - used - 6, tagColor, paper);
                }
                g.setFont(timeFont);
                int y = 31;
                for (var line : times) {
                    draw(g, line, left, y, space, ink, paper);
                    y += 15;
                }
                if (tagLine && (tag != null || !slot.room().isBlank())) {
                    g.setFont(tag != null ? tagFont : font(w < 112 ? 11.5f : 12.5f, SEMIBOLD));
                    draw(g, tag != null ? tag : slot.room(), left, y, space, tag != null ? tagColor : ink, paper);
                }
            } else if (capacity >= 2) {
                // Short: the code (and queue position), then the start time or the whole time when it fits.
                g.setFont(codeFont);
                int reserve = mark == null ? 0 : 24;
                int used = draw(g, code, left, 17, space - reserve, ink, paper);
                if (mark != null) {
                    g.setFont(font(11.5f, BOLD));
                    draw(g, mark, left + used + 5, 17, space - used - 5, tagColor, paper);
                }
                g.setFont(timeFont);
                draw(g, times.size() == 1 ? times.get(0) : time(slot.start()), left, 31, space, ink, paper);
            } else if (h >= 14) {
                // Very short: code and start time on one line.
                g.setFont(mono(11, BOLD));
                int base = h / 2 + 4;
                int used = draw(g, code, left, base, space, ink, paper);
                g.setFont(mono(11, REGULAR));
                draw(g, (mark == null ? "" : mark + " ") + time(slot.start()), left + used + 6, base,
                        space - used - 6, ink, paper);
            }
            g.dispose();
        }

        /** One line of block text: on the highlighter when this is the selected class, or on a plate over hatching. */
        private int draw(Graphics2D g, String value, int x, int y, int space, Color color, Color paper) {
            if (space <= 0) return 0;
            if (current && item.registered() && value.equals(item.code())) {
                mark(g, value, x, y, space);
            } else if (paper != null) {
                var fm = g.getFontMetrics(fit(g.getFont(), value));
                g.setColor(paper);
                g.fillRect(x - 2, y - fm.getAscent() + 1, Math.min(space, fm.stringWidth(value)) + 4, fm.getAscent() + 2);
            }
            g.setColor(color);
            return text(g, value, x, y, space);
        }
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
    }
    @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 28; }
    @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
        return Math.max(28, r.height - TOP);
    }
}
