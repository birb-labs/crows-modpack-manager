package com.birblabs.crows.starter;

import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.update.Progress;
import java.awt.BorderLayout;
import java.awt.GraphicsEnvironment;
import java.awt.event.WindowAdapter;
import java.awt.event.WindowEvent;
import java.lang.reflect.InvocationTargetException;
import javax.swing.BorderFactory;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.SwingUtilities;

public final class SwingStarterUi implements StarterUi {
    private static final String TITLE = "Crow's Modpack Manager";

    private final Messages messages;
    private JFrame frame;
    private JProgressBar bar;

    public SwingStarterUi(Messages messages) {
        this.messages = messages;
    }

    @Override
    public Progress progress() {
        if (GraphicsEnvironment.isHeadless()) {
            return (done, total) -> { };
        }
        onUiThread(this::showWindow);
        return (done, total) -> {
            var percent = total == 0 ? 0 : (int) (done * 100 / total);
            SwingUtilities.invokeLater(() -> {
                if (bar != null) {
                    bar.setIndeterminate(false);
                    bar.setValue(percent);
                }
            });
        };
    }

    @Override
    public boolean askRetry(String message) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println(message);
            return false;
        }
        var options = new String[] {messages.get("starter.retry"), messages.get("starter.cancel")};
        var choice = new int[1];
        onUiThread(() -> choice[0] = JOptionPane.showOptionDialog(frame, message, TITLE, JOptionPane.DEFAULT_OPTION,
                JOptionPane.WARNING_MESSAGE, null, options, options[0]));
        return choice[0] == 0;
    }

    @Override
    public void error(String message) {
        System.err.println(message);
        if (!GraphicsEnvironment.isHeadless()) {
            onUiThread(() -> JOptionPane.showMessageDialog(frame, message, TITLE, JOptionPane.ERROR_MESSAGE));
        }
    }

    @Override
    public void close() {
        if (frame != null) {
            onUiThread(() -> {
                frame.dispose();
                frame = null;
                bar = null;
            });
        }
    }

    private void showWindow() {
        if (frame != null) {
            return;
        }
        bar = new JProgressBar(0, 100);
        bar.setStringPainted(true);
        bar.setIndeterminate(true);
        var panel = new JPanel(new BorderLayout(0, 12));
        panel.setBorder(BorderFactory.createEmptyBorder(20, 24, 20, 24));
        panel.add(new JLabel(messages.get("starter.downloading")), BorderLayout.NORTH);
        panel.add(bar, BorderLayout.SOUTH);
        frame = new JFrame(TITLE);
        frame.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        frame.addWindowListener(new WindowAdapter() {
            @Override
            public void windowClosing(WindowEvent event) {
                System.exit(Protocol.EXIT_BLOCK);
            }
        });
        frame.add(panel);
        frame.setSize(420, 140);
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);
    }

    private static void onUiThread(Runnable action) {
        if (SwingUtilities.isEventDispatchThread()) {
            action.run();
            return;
        }
        try {
            SwingUtilities.invokeAndWait(action);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (InvocationTargetException e) {
            throw new IllegalStateException(e.getCause());
        }
    }
}
