package de.legoshi.parkourcalc.core.route.model;

import java.io.FileOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

public final class RouteWhy {

    private static final String TO = System.getProperty("pkc.route.why");
    private static final String CONSOLE = "-";
    private static final ThreadLocal<String> NOTE = new ThreadLocal<String>();
    private static final PrintStream OUT = open();
    private static volatile Runnable report;
    private static volatile long began = System.nanoTime();
    private static volatile List<FastPlayer> known = Collections.emptyList();

    private RouteWhy() {
    }

    private static PrintStream open() {
        if (TO == null || TO.equals(CONSOLE)) {
            return System.out;
        }
        try {
            return new PrintStream(new FileOutputStream(TO, true), true, "UTF-8");
        } catch (IOException e) {
            e.printStackTrace();
            return System.out;
        }
    }

    public static boolean on() {
        return TO != null;
    }

    public static void reports(Runnable wanted) {
        report = wanted;
    }

    public static void looks() {
        Runnable now = report;
        if (now != null) {
            now.run();
        }
    }

    public static void knows(List<FastPlayer> states) {
        known = states;
    }

    public static List<FastPlayer> known() {
        return known;
    }

    public static void begins(String format, Object... args) {
        began = System.nanoTime();
        says(format, args);
    }

    public static void says(String format, Object... args) {
        if (on()) {
            OUT.println("WHY " + String.format(Locale.ROOT, "%.1f s ", (System.nanoTime() - began) / 1.0e9) + String.format(Locale.ROOT, format, args));
        }
    }

    public static void notes(String reason) {
        if (on()) {
            NOTE.set(reason);
        }
    }

    public static String note() {
        String out = NOTE.get();
        NOTE.remove();
        return out;
    }
}
