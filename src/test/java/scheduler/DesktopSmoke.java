package scheduler;

import java.awt.Container;
import java.awt.Window;
import java.awt.event.WindowEvent;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import javax.swing.*;

/** Run with the unpacked distribution and an actual display, separate from headless JUnit tests. */
public final class DesktopSmoke {
    private static <T> T find(Container current, Class<T> type) {
        if (type.isInstance(current)) return type.cast(current);
        for (var child : current.getComponents()) {
            if (child instanceof Container nested) {
                T match = find(nested, type);
                if (match != null) return match;
            }
        }
        return null;
    }

    public static void main(String[] args) throws Exception {
        var done = new CountDownLatch(1);
        var failure = new AtomicReference<Throwable>();
        MainFrame.main(new String[]{"--demo"});
        SwingUtilities.invokeAndWait(() -> {
            var timer = new Timer(100, null);
            timer.addActionListener(event -> {
                for (Window window : Window.getWindows()) {
                    if (!window.isShowing() || !(window instanceof JFrame)) continue;
                    var catalog = find(window, Catalog.class);
                    if (catalog == null || catalog.selected() == null) continue;
                    timer.stop();
                    try {
                        if (find(window, WeekGrid.class).getComponentCount() != 10) {
                            throw new AssertionError("Expected ten weekly meeting blocks");
                        }
                        catalog.reveal("DS 340W");
                        if (catalog.enroll.isEnabled() || !catalog.swap.isEnabled()) {
                            throw new AssertionError("Expected a blocked enrollment with a valid swap");
                        }
                        catalog.reveal("ECON 102");
                        if (!"Join waitlist".equals(catalog.enroll.getText())) {
                            throw new AssertionError("Missing waitlist action");
                        }
                        catalog.enroll.doClick(0);
                    } catch (Throwable problem) {
                        failure.set(problem);
                    } finally {
                        // Close while the last write is in flight. The executor must drain and terminate.
                        window.dispatchEvent(new WindowEvent(window, WindowEvent.WINDOW_CLOSING));
                        done.countDown();
                    }
                    break;
                }
            });
            timer.start();
        });
        if (!done.await(25, TimeUnit.SECONDS) || failure.get() != null) {
            System.err.println("Packaged desktop failed to open and display the sample week.");
            if (failure.get() != null) failure.get().printStackTrace();
            System.exit(1);
        }
        System.out.println("Packaged desktop opened the sample week and accepted a waitlist request.");
    }
}
