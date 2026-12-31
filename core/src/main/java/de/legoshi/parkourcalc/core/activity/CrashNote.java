package de.legoshi.parkourcalc.core.activity;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class CrashNote {

    private static final String REPORTS = "crash-reports";
    private static final int MOST_LINES = 14;

    private CrashNote() {
    }

    static String lastSession(Path folder) {
        Path last = newest(folder, "*" + ActivityFile.EXTENSION);
        if (last == null || endsClosed(last)) return null;
        String crash = fresh(last);
        String text = "the session " + last.getFileName() + " ended without closing the game";
        return crash == null ? text + ", no crash report found" : text + "\n" + crash;
    }

    static String fresh(Path session) {
        Path saves = session.toAbsolutePath().getParent().getParent();
        Path game = saves == null ? null : saves.getParent();
        if (game == null) return null;
        Path report = newest(game.resolve(REPORTS), "*.txt");
        if (report == null || modified(report) < created(session)) return null;
        return report.getFileName() + "\n" + head(report);
    }

    private static boolean endsClosed(Path session) {
        try {
            byte[] all = Files.readAllBytes(session);
            int from = Math.max(0, all.length - 400);
            return new String(all, from, all.length - from, StandardCharsets.UTF_8).contains(ActivityFile.CLOSED);
        } catch (IOException e) {
            return true;
        }
    }

    private static String head(Path report) {
        try {
            List<String> lines = Files.readAllLines(report, StandardCharsets.UTF_8);
            StringBuilder text = new StringBuilder();
            int taken = 0;
            boolean inside = false;
            for (String line : lines) {
                if (line.startsWith("Description:")) inside = true;
                if (!inside || line.trim().isEmpty()) continue;
                if (line.startsWith("A detailed walkthrough") || taken++ >= MOST_LINES) break;
                text.append(text.length() == 0 ? "" : "\n").append(line.trim());
            }
            return text.toString();
        } catch (IOException e) {
            return "";
        }
    }

    private static Path newest(Path folder, String glob) {
        if (!Files.isDirectory(folder)) return null;
        Path best = null;
        try (DirectoryStream<Path> files = Files.newDirectoryStream(folder, glob)) {
            for (Path file : files) {
                if (best == null || modified(file) > modified(best)) best = file;
            }
        } catch (IOException e) {
            return null;
        }
        return best;
    }

    private static long modified(Path file) {
        try {
            return Files.getLastModifiedTime(file).toMillis();
        } catch (IOException e) {
            return 0L;
        }
    }

    private static long created(Path session) {
        String name = session.getFileName().toString();
        try {
            return java.time.LocalDateTime.parse(name.substring(0, 19), java.time.format.DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss"))
                    .atZone(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli();
        } catch (RuntimeException e) {
            return Long.MAX_VALUE;
        }
    }
}
