package com.birblabs.crows.app;

import com.birblabs.crows.core.DataDirs;
import com.birblabs.crows.core.Messages;
import com.birblabs.crows.core.Os;
import com.birblabs.crows.core.Protocol;
import com.birblabs.crows.core.Settings;
import java.awt.GraphicsEnvironment;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Locale;
import javax.swing.JOptionPane;
import javax.swing.JTextArea;

/**
 * Takes the place of the Java program in a release: the starter runs this class by name, and it runs the native
 * program shipped beside it.
 */
public final class AppMain {
    private AppMain() {
    }

    public static void main(String[] args) throws Exception {
        var jar = Path.of(AppMain.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        var arguments = new ArrayList<String>();
        var version = System.getProperty(Protocol.VERSION);
        if (version != null) {
            arguments.add("--version");
            arguments.add(version);
        }
        var starter = System.getProperty(Protocol.PARENT_PID);
        if (starter != null) {
            arguments.add("--parent");
            arguments.add(starter);
        }
        // Windows runs no shutdown hook on a killed process, so the program watches this one too.
        arguments.add("--parent");
        arguments.add(Long.toString(ProcessHandle.current().pid()));
        var settings = Settings.load(DataDirs.current().settings(), Locale.getDefault());
        var messages = Messages.load(settings.language());
        System.exit(new Bridge(jar.getParent(), System.getenv(), Os.current(), arguments, messages,
                AppMain::show, System.out).run());
    }

    private static void show(String text) {
        if (GraphicsEnvironment.isHeadless()) {
            System.err.println(text);
            return;
        }
        var area = new JTextArea(text, 0, 40);
        area.setLineWrap(true);
        area.setWrapStyleWord(true);
        area.setEditable(false);
        area.setOpaque(false);
        JOptionPane.showMessageDialog(null, area, "Crow's Modpack Manager", JOptionPane.WARNING_MESSAGE);
    }
}
