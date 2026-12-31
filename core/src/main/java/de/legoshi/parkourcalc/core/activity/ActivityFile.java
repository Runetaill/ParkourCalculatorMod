package de.legoshi.parkourcalc.core.activity;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;

final class ActivityFile {

    static final String EXTENSION = ".txt";
    static final String CLOSED = "game closed";
    private static final DateTimeFormatter NAME = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss");
    private static final DateTimeFormatter CLOCK = DateTimeFormatter.ofPattern("HH:mm:ss.S");
    private static final String FURTHER_LINE = "\n                      ";
    private static final long MERGE_NANOS = 1_500_000_000L;
    private static final long MOST_CHARS = 60_000_000L;

    private final Path path;
    private final BufferedWriter out;
    private final ScheduledExecutorService worker;
    private String heldKind;
    private String heldText;
    private LocalTime heldAt;
    private long heldNanos;
    private int heldCount;
    private long written;

    private ActivityFile(Path path, BufferedWriter out) {
        this.path = path;
        this.out = out;
        this.worker = Executors.newSingleThreadScheduledExecutor(r -> {
            Thread t = new Thread(r, "pkc-activity");
            t.setDaemon(true);
            return t;
        });
    }

    static ActivityFile open(Path folder, List<String> header) {
        try {
            Files.createDirectories(folder);
            Path path = folder.resolve(NAME.format(LocalDateTime.now()) + EXTENSION);
            BufferedWriter out = Files.newBufferedWriter(path, StandardCharsets.UTF_8);
            for (String line : header) {
                out.write(line);
                out.newLine();
            }
            out.newLine();
            out.flush();
            ActivityFile file = new ActivityFile(path, out);
            file.worker.scheduleWithFixedDelay(file::rest, 1, 1, TimeUnit.SECONDS);
            Runtime.getRuntime().addShutdownHook(new Thread(file::close, "pkc-activity-close"));
            return file;
        } catch (IOException e) {
            return null;
        }
    }

    Path sibling(String suffix) {
        String name = path.getFileName().toString();
        return path.resolveSibling(name.substring(0, name.length() - EXTENSION.length()) + suffix);
    }

    Path path() {
        return path;
    }

    void add(String kind, String text) {
        LocalTime at = LocalTime.now();
        long nanos = System.nanoTime();
        execute(() -> take(kind, text, at, nanos));
    }

    void addLater(String kind, Supplier<List<String>> lines) {
        LocalTime at = LocalTime.now();
        long nanos = System.nanoTime();
        execute(() -> {
            for (String line : lines.get()) take(kind, line, at, nanos);
        });
    }

    private void execute(Runnable task) {
        try {
            worker.execute(() -> {
                try {
                    task.run();
                } catch (RuntimeException e) {
                    take("log", "could not describe an event: " + e, LocalTime.now(), System.nanoTime());
                }
            });
        } catch (RejectedExecutionException ignored) {
        }
    }

    private void take(String kind, String text, LocalTime at, long nanos) {
        if (heldText != null && heldKind.equals(kind) && heldText.equals(text) && nanos - heldNanos < MERGE_NANOS) {
            heldCount++;
            heldNanos = nanos;
            return;
        }
        release();
        heldKind = kind;
        heldText = text;
        heldAt = at;
        heldNanos = nanos;
        heldCount = 1;
    }

    private void release() {
        if (heldText == null) return;
        String text = heldText.replace("\r", "").replace("\n", FURTHER_LINE);
        write(line(heldAt, heldKind, heldCount > 1 ? text + "  (" + heldCount + "x)" : text));
        heldText = null;
    }

    static String line(LocalTime at, String kind, String text) {
        StringBuilder line = new StringBuilder(CLOCK.format(at)).append("  ").append(kind);
        for (int i = kind.length(); i < 10; i++) line.append(' ');
        return line.append(text).toString();
    }

    private void write(String line) {
        if (written > MOST_CHARS) return;
        written += line.length();
        try {
            out.write(line);
            out.newLine();
        } catch (IOException e) {
            written = Long.MAX_VALUE;
        }
    }

    private void rest() {
        if (heldText != null && System.nanoTime() - heldNanos > MERGE_NANOS) release();
        flush();
    }

    private void flush() {
        try {
            out.flush();
        } catch (IOException e) {
            written = Long.MAX_VALUE;
        }
    }

    void close() {
        if (worker.isShutdown()) return;
        String crash = CrashNote.fresh(path);
        if (crash != null) add("crash", crash);
        add("game", CLOSED);
        execute(() -> {
            release();
            flush();
        });
        worker.shutdown();
        try {
            worker.awaitTermination(3, TimeUnit.SECONDS);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
