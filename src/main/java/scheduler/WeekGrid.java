package scheduler;

import static scheduler.Style.*;

import java.awt.*;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.*;
import scheduler.Plan.Item;

/** A five-column calendar. Each meeting is a keyboard-focusable Swing button. */
final class WeekGrid extends JPanel implements Scrollable {
    private static final int LEFT = 63, TOP = 50, BOTTOM = 14;
    private int first, last;
    private final Consumer<Item> select;

    WeekGrid(Consumer<Item> select) {
        super(null);
        this.select = select;
        setBackground(WHITE);
        getAccessibleContext().setAccessibleName("Weekly schedule, Monday through Friday");
    }

    void display(List<Item> items, Item current) {
        removeAll();
        first = 8;
        last = 17;
        var conflicts = current == null ? List.<Item>of() : Plan.conflicts(items, current);
        boolean canPreview = current != null && !current.registered() && conflicts.isEmpty();
        for (var item : items) {
            if (!item.registered() && !(canPreview && item.equals(current))) continue;
            var meeting = item.meeting();
            if (meeting.days() == 0) continue;
            first = Math.min(first, meeting.start() / 60);
            last = Math.max(last, (meeting.end() + 59) / 60);
            for (int day = 0; day < 5; day++) {
                if ((meeting.days() & (1 << day)) != 0) add(new Block(item, day, item.equals(current), conflicts.contains(item)));
            }
        }
        setPreferredSize(new Dimension(440, TOP + BOTTOM + (last - first) * 54));
        revalidate();
        repaint();
    }

    private int x(int day) { return LEFT + (getWidth() - LEFT) * day / 5; }
    private int y(int minute) {
        double hours = (minute / 60d - first) / (last - first);
        return TOP + (int) Math.round(hours * (getHeight() - TOP - BOTTOM));
    }

    @Override public void doLayout() {
        for (var child : getComponents()) {
            Block block = (Block) child;
            var slot = block.item.meeting();
            int h = y(slot.end()) - y(slot.start());
            int inset = h > 16 ? 3 : 0;
            int d = block.day;
            block.setBounds(x(d) + 4, y(slot.start()) + inset, x(d + 1) - x(d) - 8,
                    Math.max(1, h - inset * 2));
        }
    }

    @Override protected void paintComponent(Graphics graphics) {
        super.paintComponent(graphics);
        var g = graphics(graphics);
        g.setColor(new Color(0xf9fafc));
        g.fillRect(0, 0, getWidth(), TOP);
        String[] names = {"Monday", "Tuesday", "Wednesday", "Thursday", "Friday"};
        for (int i = 0; i < names.length; i++) {
            g.setColor(LINE);
            g.drawLine(x(i), 0, x(i), getHeight() - BOTTOM);
            g.setFont(font(13, true));
            g.setColor(INK);
            String day = x(1) - x(0) < 105 ? DAYS[i] : names[i];
            g.drawString(day, (x(i) + x(i + 1) - g.getFontMetrics().stringWidth(day)) / 2, 30);
        }
        g.setFont(font(12, false));
        for (int hour = first; hour <= last; hour++) {
            int top = y(hour * 60);
            g.setColor(LINE);
            g.drawLine(LEFT, top, getWidth(), top);
            g.setColor(MUTED);
            g.drawString(time(hour * 60), 11, top + 5);
        }
        g.dispose();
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
            setCursor(Cursor.getPredefinedCursor(Cursor.HAND_CURSOR));
            String info = item + "  ·  " + meeting(item.meeting()) + "  " + item.meeting().room()
                    + "  ·  " + (item.registered() ? item.status() : "Preview");
            getAccessibleContext().setAccessibleName(DAYS[day] + " " + info);
            setToolTipText(" " + info);
            addActionListener(e -> select.accept(item));
        }

        @Override protected void paintComponent(Graphics graphics) {
            var g = graphics(graphics);
            var palette = item.palette();
            int w = getWidth(), h = getHeight();
            g.setColor(item.registered() ? palette.fill() : WHITE);
            g.fillRoundRect(1, 1, w - 2, h - 2, 14, 14);
            g.setColor(palette.edge());
            boolean highlighted = conflict || current || hasFocus() || getModel().isRollover();
            if (!item.confirmed() || highlighted) {
                g.setStroke(item.confirmed() ? new BasicStroke(2f) :
                        new BasicStroke(1.7f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 2f, new float[]{5,3}, 0));
                if (hasFocus()) g.setColor(INK);
                if (conflict) g.setColor(DANGER);
                g.drawRoundRect(1, 1, w - 3, h - 3, 14, 14);
            }
            if (item.confirmed()) g.fillRoundRect(2, 6, 4, h - 12, 4, 4);
            int left = w < 110 ? 8 : 12;
            int space = w - left - 4;
            g.setColor(palette.text());
            g.setFont(font(w < 123 ? 11 : 13, true));
            text(g, item.code(), left, Math.min(h / 2 + 4, 21), space);
            var slot = item.meeting();
            g.setFont(font(w < 110 ? 10 : 12, false));
            if (h > 41) text(g, time(slot.start()) + "–" + time(slot.end()), left, 38, space);
            if (h > 58) {
                String lastLine = item.confirmed() ? slot.room() : item.registered() ? item.status() : "Preview";
                text(g, lastLine, left, 55, space);
            }
            g.dispose();
        }
    }

    @Override public Dimension getPreferredScrollableViewportSize() { return getPreferredSize(); }
    @Override public boolean getScrollableTracksViewportWidth() { return true; }
    @Override public boolean getScrollableTracksViewportHeight() {
        return getParent() != null && getParent().getHeight() >= getPreferredSize().height;
    }
    @Override public int getScrollableUnitIncrement(Rectangle r, int orientation, int direction) { return 32; }
    @Override public int getScrollableBlockIncrement(Rectangle r, int orientation, int direction) {
        return Math.max(32, r.height - TOP);
    }
}
