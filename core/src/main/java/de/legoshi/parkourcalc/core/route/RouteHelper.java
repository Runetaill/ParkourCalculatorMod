package de.legoshi.parkourcalc.core.route;

import com.google.gson.Gson;
import de.legoshi.parkourcalc.core.route.RouteAsk.Progress;
import de.legoshi.parkourcalc.core.route.RouteAsk.Route;
import de.legoshi.parkourcalc.core.route.model.RouteSight;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStreamReader;
import java.lang.management.ManagementFactory;
import java.net.URL;
import java.net.URLDecoder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.function.Supplier;

final class RouteHelper {

    private static final int CORES = Runtime.getRuntime().availableProcessors();
    private static final boolean MANY_CORES = CORES >= 8;
    private static final long FULL_MEMORY = full(CORES);
    private static final int WIDE_CORES = 16;
    private static final int MOST_THREADS = 16;
    private static final long LEAST_MEMORY = 512L;
    private static final long ENOUGH_MEMORY = 900L;
    private static final int LONG_SILENT = 3;
    private static final long REST_NANOS = 120_000_000_000L;
    private static final long START_AGAIN_NANOS = 10_000_000_000L;
    private static final long WATCH_MILLIS = 1000L;
    private static final int MOST_SILENT = 30;
    private static final long MOST_LINGER_NANOS = 2_000_000_000L;
    private static final int MOST_STARTS = 3;
    private static final boolean WINDOWS = System.getProperty("os.name", "").toLowerCase(Locale.ROOT).startsWith("windows");
    private static final File NICE = new File("/usr/bin/nice");
    private static final List<String> FOREIGN_FLAGS = Arrays.asList("_JAVA_OPTIONS", "JAVA_TOOL_OPTIONS", "JDK_JAVA_OPTIONS");

    private static RouteHelper current;
    private static long startedAt;
    private static int starts;
    private static volatile long wantedAt;
    private static volatile boolean starting;
    private static volatile boolean careful;

    final Process process;
    private final long memory;
    private final long most;
    private final DataOutputStream out;
    private final ExecutorService sends = Executors.newSingleThreadExecutor(r -> daemon("pkc-route-helper-send", r));
    private volatile boolean ready;
    private volatile boolean over;
    private volatile boolean full;
    private volatile RouteRun run;
    private volatile int runs;
    private volatile int silent;
    private volatile String state = "";

    private RouteHelper(Process process, long memory, long most) {
        this.process = process;
        this.memory = memory;
        this.most = most;
        out = new DataOutputStream(new BufferedOutputStream(process.getOutputStream(), 1 << 16));
    }

    static synchronized RouteHelper ready() {
        wantedAt = System.nanoTime();
        return current != null && current.ready && !current.over && !current.lingers() ? current : null;
    }

    static synchronized boolean isLost() {
        return !starting && starts >= MOST_STARTS;
    }

    static synchronized void triesAgain() {
        starts = Math.min(starts, MOST_STARTS - 1);
    }

    static synchronized void wanted(Supplier<String> rules, long most) {
        long now = System.nanoTime();
        wantedAt = now;
        if (current != null && !current.over && current.most != most && current.rests() && now - startedAt > START_AGAIN_NANOS) {
            current.close();
            starts = 0;
        }
        if (current != null && !current.over || starting || starts >= MOST_STARTS || startedAt != 0L && now - startedAt < START_AGAIN_NANOS) return;
        starts++;
        startedAt = now;
        starting = true;
        String version = rules.get();
        daemon("pkc-route-helper-start", () -> start(version, most)).start();
    }

    private static Thread daemon(String name, Runnable body) {
        Thread t = new Thread(body, name);
        t.setDaemon(true);
        return t;
    }

    private static void start(String version, long most) {
        try {
            long memory = memory(CORES, megabytes("getTotalPhysicalMemorySize"), megabytes("getFreePhysicalMemorySize"), careful ? 0L : most);
            ProcessBuilder builder = new ProcessBuilder(command(memory, version)).directory(new File(System.getProperty("java.io.tmpdir")));
            builder.environment().keySet().removeAll(FOREIGN_FLAGS);
            RouteHelper h = new RouteHelper(builder.start(), memory, most);
            daemon("pkc-route-helper-out", h::read).start();
            daemon("pkc-route-helper-err", h::errors).start();
            daemon("pkc-route-helper-watch", h::watch).start();
            Runtime.getRuntime().addShutdownHook(new Thread(h.process::destroy));
            synchronized (RouteHelper.class) {
                current = h;
            }
            RouteWire.json(new RouteAsk());
        } catch (IOException | RuntimeException e) {
            System.out.println("[PKC-ROUTE] own process not started: " + e);
            starting = false;
        }
    }

    int threads(int least) {
        return threads(least, CORES, memory);
    }

    static int threads(int least, int cores, long memory) {
        return memory < FULL_MEMORY ? least : Math.max(least, Math.min(MOST_THREADS, cores / 2));
    }

    private static long full(int cores) {
        return cores >= 8 ? 2500L : 900L;
    }

    static long memory(int cores, long total, long free, long most) {
        long least = Math.max(LEAST_MEMORY, Math.min(ENOUGH_MEMORY, total / 5L));
        long usual = Math.max(least, Math.min(full(cores), Math.min(total / 5L, free / 2L)));
        return cores < WIDE_CORES ? usual : Math.max(usual, Math.min(most, Math.min(total / 5L, free / 3L)));
    }

    static int cleaners(int cores) {
        return Math.max(1, Math.min(cores >= WIDE_CORES ? 12 : 4, cores / 2));
    }

    static int lookers(int cores) {
        int all = cleaners(cores);
        return Math.max(1, all - Math.max(1, all / 6));
    }

    private static List<String> command(long memory, String version) throws IOException {
        List<String> all = new ArrayList<String>();
        if (!WINDOWS && NICE.canExecute()) Collections.addAll(all, NICE.getPath(), "-n", "10");
        File bin = new File(System.getProperty("java.home"), "bin");
        File java = new File(bin, WINDOWS ? "java.exe" : "java");
        all.add(java.exists() || !WINDOWS ? java.getPath() : new File(bin, "javaw.exe").getPath());
        Collections.addAll(all, "-Xmx" + memory + "m", "-Xms" + Math.min(256L, memory) + "m", "-XX:+UseG1GC",
                "-XX:InitiatingHeapOccupancyPercent=30", "-XX:MinHeapFreeRatio=10", "-XX:MaxHeapFreeRatio=30",
                "-XX:ParallelGCThreads=" + cleaners(CORES), "-XX:ConcGCThreads=" + lookers(CORES),
                "-XX:+IgnoreUnrecognizedVMOptions", "-XX:PerMethodTrapLimit=" + (MANY_CORES ? 100 : 0), "-XX:+ExitOnOutOfMemoryError",
                "-XX:CompilerThreadPriority=0");
        if (System.getProperty("java.specification.version", "").startsWith("1.")) Collections.addAll(all, "-XX:FreqInlineSize=120", "-XX:InlineSmallCode=1000");
        Collections.addAll(all, "-XX:+DisplayVMOutputToStderr", "-Djava.awt.headless=true");
        for (String name : System.getProperties().stringPropertyNames()) {
            if (name.startsWith("pkc.")) all.add("-D" + name + "=" + System.getProperty(name));
        }
        Collections.addAll(all, "-cp", place(RouteHelper.class) + File.pathSeparator + place(Gson.class), RouteHelper.class.getName() + "Main", version);
        return all;
    }

    private static long megabytes(String method) {
        try {
            Class<?> own = Class.forName("com.sun.management.OperatingSystemMXBean");
            return (Long) own.getMethod(method).invoke(ManagementFactory.getOperatingSystemMXBean()) >> 20;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 5L * FULL_MEMORY;
        }
    }

    private static String place(Class<?> c) throws IOException {
        String entry = c.getName().replace('.', '/') + ".class";
        URL url = c.getClassLoader().getResource(entry);
        String at = String.valueOf(url);
        if (at.startsWith("jar:")) at = at.substring(4, at.lastIndexOf("!/"));
        else if (at.endsWith(entry)) at = at.substring(0, at.length() - entry.length());
        if (!at.startsWith("file:")) throw new IOException("not a plain file: " + url);
        return new File(URLDecoder.decode(at.substring(5).replace("+", "%2B"), "UTF-8")).getPath();
    }

    private boolean rests() {
        RouteRun now = run;
        return now == null || now.progress().over;
    }

    private boolean lingers() {
        RouteRun now = run;
        return now != null && now.lingers();
    }

    boolean isOver() {
        return over;
    }

    boolean isFull() {
        return full;
    }

    void press(RouteRun next, RouteAsk ask, RouteJob.Worlds worlds) {
        run = next;
        int id = ++runs;
        silent = 0;
        send(() -> RouteWire.press(out, id, ask, worlds));
    }

    void tell(int type, RouteRun from) {
        int id = runs;
        if (run == from) send(() -> RouteWire.send(out, type, id, null));
    }

    private interface Sending {
        void run() throws IOException;
    }

    private void send(Sending what) {
        try {
            sends.execute(() -> {
                try {
                    if (!over) what.run();
                } catch (IOException gone) {
                    close();
                }
            });
        } catch (RejectedExecutionException closed) {
            over = true;
        }
    }

    private void read() {
        try {
            DataInputStream in = new DataInputStream(new BufferedInputStream(process.getInputStream(), 1 << 16));
            while (true) {
                int type = in.readByte();
                int id = in.readInt();
                String text = RouteWire.text(in);
                if (silent > LONG_SILENT) System.out.println("[PKC-ROUTE] own process: back after " + silent + " s without a word");
                silent = 0;
                RouteRun now = id == runs ? run : null;
                if (type == RouteWire.READY) {
                    synchronized (RouteHelper.class) {
                        ready = true;
                        starting = false;
                        starts = 0;
                    }
                    System.out.println("[PKC-ROUTE] own process ready after " + (System.nanoTime() - startedAt) / 1_000_000L + " ms, " + memory + " MB");
                } else if (type == RouteWire.ALIVE) {
                    state = text;
                } else if (type == RouteWire.LINE) {
                    System.out.println(text);
                } else if (type == RouteWire.ROUTE && now != null) {
                    now.route(RouteWire.read(text, Route.class));
                } else if (type == RouteWire.PROGRESS && now != null) {
                    now.progress(RouteWire.read(text, Progress.class));
                } else if (type == RouteWire.SIGHT && now != null) {
                    now.sight(RouteWire.read(text, RouteSight.class));
                }
            }
        } catch (IOException | RuntimeException gone) {
            careful |= !over && !full && memory > FULL_MEMORY;
            close();
        }
    }

    private void errors() {
        try (BufferedReader in = new BufferedReader(new InputStreamReader(process.getErrorStream(), "UTF-8"))) {
            for (String line = in.readLine(); line != null; line = in.readLine()) {
                full |= line.contains("OutOfMemoryError");
                System.out.println("[PKC-ROUTE] own process: " + line);
            }
        } catch (IOException gone) {
            close();
        }
    }

    private void watch() {
        while (!over) {
            try {
                Thread.sleep(WATCH_MILLIS);
            } catch (InterruptedException e) {
                close();
            }
            send(() -> RouteWire.send(out, RouteWire.ALIVE, 0, null));
            boolean rests = rests();
            RouteRun now = run;
            silent = ready && rests ? 0 : silent + 1;
            if (rests && System.nanoTime() - wantedAt > REST_NANOS) {
                close();
            } else if (now != null && now.lingers(MOST_LINGER_NANOS)) {
                System.out.println("[PKC-ROUTE] own process: still busy after Stop, it is closed. " + state);
                close();
            } else if (silent > MOST_SILENT) {
                System.out.println("[PKC-ROUTE] own process: no word for " + silent + " s, it is closed. " + megabytes("getFreePhysicalMemorySize") + " MB of memory free, before that: " + state);
                close();
            }
        }
    }

    void close() {
        over = true;
        if (!ready) starting = false;
        process.destroyForcibly();
        sends.shutdown();
    }
}
