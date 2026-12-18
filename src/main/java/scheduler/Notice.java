package scheduler;

import static scheduler.Style.*;

import java.awt.*;
import javax.accessibility.AccessibleContext;
import javax.accessibility.AccessibleRole;
import javax.swing.*;

/**
 * A service notice at the top of the content area. It lies over the page instead of pushing it down, so nothing
 * moves under the pointer. Results leave by themselves, but not while the pointer or the keyboard focus is on the
 * notice; errors and warnings stay until dismissed. Long messages wrap. It slides in over about 150 ms unless reduced
 * motion is requested.
 */
final class Notice extends JPanel {
    private static final int STEP = 15, DURATION = 150, LINGER = 6000, HOLD = 1500, SHADE = 6;
    private final JLabel mark = new JLabel();
    private final JTextArea text = new Prose(true);
    private final JButton dismiss = button("Dismiss", Kind.QUIET);
    private final Timer slide = new Timer(STEP, null);
    private final Timer linger = new Timer(LINGER, e -> expire());
    private Signal signal = Signal.INFO;
    private float reveal;

    Notice() {
        super(new BorderLayout(12, 0));
        setName("notice");
        setOpaque(false);
        setBorder(BorderFactory.createEmptyBorder(10, 24, 10 + SHADE, 16));
        text.setFont(font(14, SEMIBOLD));
        text.setForeground(INK);
        text.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
        mark.setVerticalAlignment(SwingConstants.TOP);
        mark.setBorder(BorderFactory.createEmptyBorder(3, 0, 0, 0));
        dismiss.setFont(font(13, BOLD));
        dismiss.setIcon(Glyph.CLOSE);
        dismiss.setMargin(new Insets(4, 8, 4, 10));
        dismiss.getAccessibleContext().setAccessibleName("Dismiss notice");
        dismiss.addActionListener(e -> hideNotice());
        var east = new JPanel(new BorderLayout());
        east.setOpaque(false);
        east.add(dismiss, BorderLayout.NORTH);
        add(mark, BorderLayout.WEST);
        add(text);
        add(east, BorderLayout.EAST);
        linger.setRepeats(false);
        slide.addActionListener(e -> {
            reveal = Math.min(1f, reveal + (float) STEP / DURATION);
            if (reveal >= 1f) slide.stop();
            settle();
        });
        setVisible(false);
    }

    /** Show a message with its signal aspect. CLEAR and INFO leave by themselves. */
    void show(String message, Signal kind) {
        signal = kind;
        mark.setIcon(kind.icon(18));
        text.setText(message);
        getAccessibleContext().setAccessibleName(message);
        getAccessibleContext().firePropertyChange(AccessibleContext.ACCESSIBLE_NAME_PROPERTY, null, message);
        linger.stop();
        boolean wasVisible = isVisible() && reveal > 0;
        setVisible(true);
        if (motion() && !wasVisible) {
            reveal = 0f;
            slide.restart();
        } else {
            slide.stop();
            reveal = 1f;
        }
        if (kind == Signal.CLEAR || kind == Signal.INFO) {
            linger.setInitialDelay(LINGER);
            linger.restart();
        }
        settle();
    }

    void hideNotice() {
        linger.stop();
        slide.stop();
        reveal = 0f;
        setVisible(false);
        settle();
    }

    /** A result leaves after a while, unless someone is reading it or about to dismiss it. */
    private void expire() {
        if (held()) {
            linger.setInitialDelay(HOLD);
            linger.restart();
        } else {
            hideNotice();
        }
    }

    private boolean held() {
        if (!isShowing() || GraphicsEnvironment.isHeadless()) return false;
        try {
            if (getMousePosition(true) != null) return true;
        } catch (HeadlessException noPointer) {
            return false;
        }
        var focus = KeyboardFocusManager.getCurrentKeyboardFocusManager().getFocusOwner();
        return focus != null && SwingUtilities.isDescendingFrom(focus, this);
    }

    /** Lay out the overlay again and repaint the page under it. */
    private void settle() {
        revalidate();
        var parent = getParent();
        if (parent != null) parent.repaint();
        repaint();
    }

    /** How far the bar is still above its resting place while it slides in. */
    int offset(int height) {
        return -Math.round(height * (1f - reveal));
    }

    /** Timers stop with the window, so nothing is left to fire after it closes. */
    @Override public void removeNotify() {
        linger.stop();
        slide.stop();
        super.removeNotify();
    }

    String message() { return isVisible() ? text.getText() : ""; }
    Signal signal() { return signal; }

    @Override public Dimension getPreferredSize() {
        var insets = getInsets();
        int width = getParent() == null || getParent().getWidth() == 0 ? 900 : getParent().getWidth();
        int textWidth = Math.max(120, width - insets.left - insets.right - 18 - 24
                - dismiss.getPreferredSize().width);
        text.setSize(textWidth, Short.MAX_VALUE);
        int height = Math.max(text.getPreferredSize().height, dismiss.getPreferredSize().height)
                + insets.top + insets.bottom;
        return new Dimension(width, height);
    }

    @Override protected void paintComponent(Graphics graphics) {
        var g = graphics(graphics);
        int w = getWidth(), h = getHeight() - SHADE;
        g.setColor(signal.tint);
        g.fillRect(0, 0, w, h);
        g.setColor(signal.mark);
        g.fillRect(0, 0, 6, h);
        g.fillRect(0, h - 2, w, 2);
        // A soft edge below, so the bar reads as lying over the page.
        g.setPaint(new GradientPaint(0, h, SHADOW, 0, h + SHADE, SHADOW_CLEAR));
        g.fillRect(0, h, w, SHADE);
        g.dispose();
    }

    @Override public AccessibleContext getAccessibleContext() {
        if (accessibleContext == null) {
            accessibleContext = new AccessibleJPanel() {
                @Override public AccessibleRole getAccessibleRole() { return AccessibleRole.ALERT; }
            };
        }
        return accessibleContext;
    }
}
