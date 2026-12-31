package de.legoshi.parkourcalc.core.activity;

import java.io.PrintStream;
import java.util.HashMap;
import java.util.Map;

final class ErrorTap extends PrintStream {

    private static final String OURS = "de.legoshi.parkourcalc";
    private static final int MOST_FRAMES = 12;
    private static final int MOST_REPEATS = 3;

    private final PrintStream behind;
    private final Map<String, Integer> seen = new HashMap<>();

    private ErrorTap(PrintStream behind) {
        super(behind, true);
        this.behind = behind;
    }

    static void install() {
        System.setErr(new ErrorTap(System.err));
        System.setOut(new ErrorTap(System.out));
    }

    @Override
    public void println(Object value) {
        if (value instanceof Throwable) error((Throwable) value);
        behind.println(value);
    }

    @Override
    public void println(String text) {
        if (text != null && text.startsWith("[") && (text.startsWith("[PKC") || text.startsWith("[ParkourCalculator]"))) {
            ActivityLog.add("mod", text);
        }
        behind.println(text);
    }

    private void error(Throwable error) {
        if (!isOurs(error)) return;
        String text = describe(error);
        int count;
        synchronized (seen) {
            count = seen.merge(text, 1, Integer::sum);
        }
        if (count < MOST_REPEATS) ActivityLog.add("ERROR", text);
        else if (count == MOST_REPEATS) ActivityLog.add("ERROR", error + " (again, further ones are not listed)");
    }

    static boolean isOurs(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            for (StackTraceElement frame : t.getStackTrace()) {
                if (frame.getClassName().startsWith(OURS)) return true;
            }
            if (t.getCause() == t) break;
        }
        return false;
    }

    static String describe(Throwable error) {
        StringBuilder text = new StringBuilder(error.toString());
        StackTraceElement[] frames = error.getStackTrace();
        for (int i = 0; i < Math.min(MOST_FRAMES, frames.length); i++) text.append("\nat ").append(frames[i]);
        if (error.getCause() != null && error.getCause() != error) text.append("\ncaused by ").append(describe(error.getCause()));
        return text.toString();
    }
}
