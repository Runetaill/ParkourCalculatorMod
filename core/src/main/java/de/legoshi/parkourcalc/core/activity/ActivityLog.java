package de.legoshi.parkourcalc.core.activity;

import java.nio.file.Path;
import java.util.List;
import java.util.function.Supplier;

public final class ActivityLog {

    private static volatile ActivityFile file;

    private ActivityLog() {
    }

    public static void start(Path folder, List<String> header) {
        if (file != null || Boolean.getBoolean("pkc.activity.off")) return;
        ActivityFile opened = ActivityFile.open(folder, header);
        if (opened == null) return;
        file = opened;
        ErrorTap.install();
    }

    public static boolean isOn() {
        return file != null;
    }

    public static void add(String kind, String text) {
        ActivityFile target = file;
        if (target != null) target.add(kind, text);
    }

    public static void addLater(String kind, Supplier<List<String>> lines) {
        ActivityFile target = file;
        if (target != null) target.addLater(kind, lines);
    }

    static Path sibling(String suffix) {
        ActivityFile target = file;
        return target == null ? null : target.sibling(suffix);
    }

    static void stop() {
        ActivityFile target = file;
        file = null;
        if (target != null) target.close();
    }
}
