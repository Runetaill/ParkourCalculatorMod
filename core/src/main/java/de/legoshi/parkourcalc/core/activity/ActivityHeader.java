package de.legoshi.parkourcalc.core.activity;

import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class ActivityHeader {

    private static final List<String> WITHOUT = Arrays.asList("tickInfoStats", "recentFiles");

    private ActivityHeader() {
    }

    public static List<String> lines(String modVersion, String mcVersion, Path folder, Object settings, Object defaults) {
        List<String> lines = new ArrayList<>();
        lines.add("PKC activity log. Local file, nothing is sent anywhere.");
        lines.add("mod " + modVersion + ", Minecraft " + mcVersion + ", Java " + System.getProperty("java.version") + ", "
                + System.getProperty("os.name") + ", " + Runtime.getRuntime().availableProcessors() + " threads, "
                + (Runtime.getRuntime().maxMemory() >> 20) + " MB, started " + java.time.LocalDateTime.now().withNano(0));
        lines.add("Ticks count from 1 as in the input table. An edit is written up to half a second after the click that made it.");
        lines.add("When one of several equal ticks in a row is added or removed, the log names the last one of them.");
        lines.add("Settings that are not the default: " + differences(texts(defaults), texts(settings), " = ", false));
        String last = CrashNote.lastSession(folder);
        if (last != null) lines.add("Before this: " + last);
        return lines;
    }

    static Map<String, String> texts(Object holder) {
        Map<String, String> texts = new LinkedHashMap<>();
        for (Field field : holder.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || WITHOUT.contains(field.getName())) continue;
            try {
                texts.put(field.getName(), TasDiff.text(field.get(holder)));
            } catch (IllegalAccessException ignored) {
            }
        }
        return texts;
    }

    static String differences(Map<String, String> before, Map<String, String> after, String joint, boolean both) {
        List<String> parts = new ArrayList<>();
        for (Map.Entry<String, String> entry : after.entrySet()) {
            String was = before.get(entry.getKey());
            if (!entry.getValue().equals(was)) parts.add(entry.getKey() + joint + (both ? was + " to " : "") + entry.getValue());
        }
        return parts.isEmpty() ? "none" : String.join(", ", parts);
    }

    public static final class Changes {
        private Map<String, String> known;

        public Changes(Object settings) {
            known = texts(settings);
        }

        public void saved(Object settings) {
            if (!ActivityLog.isOn()) return;
            Map<String, String> now = texts(settings);
            if (now.equals(known)) return;
            ActivityLog.add("setting", differences(known, now, ": ", true));
            known = now;
        }
    }
}
