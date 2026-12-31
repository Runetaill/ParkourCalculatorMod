package de.legoshi.parkourcalc.core.activity;

import de.legoshi.parkourcalc.core.perf.Perf;

import java.lang.management.GarbageCollectorMXBean;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.IntFunction;
import java.util.function.IntSupplier;
import java.util.function.LongSupplier;
import java.util.function.Supplier;

public final class ActivityWatch {

    private static final long SECOND = 1_000_000_000L;
    private static final long SLOW_NANOS = 150_000_000L;
    private static final long AWAY_NANOS = 8 * SECOND;
    private static final long PART_NANOS = 15_000_000L;
    private static final long REST_NANOS = 400_000_000L;
    private static final long PROGRESS_NANOS = SECOND;
    private static final long SLOW_REST_NANOS = 5 * SECOND;
    private static final int MOST_PARTS = 4;
    private static final int MOST_SPANS = 6;

    private final List<Job> jobs = new ArrayList<>();
    private final List<GarbageCollectorMXBean> collectors = ManagementFactory.getGarbageCollectorMXBeans();
    private LongSupplier selectionRevision = () -> 0L;
    private Supplier<Collection<Integer>> selection = ArrayList::new;
    private long selectionSeen;
    private long selectionChangedAt;
    private long lastFrame;
    private long cleaning;
    private long cleaningReadAt;
    private long minuteAt;
    private long secondAt;
    private int minuteFrames;
    private int secondFrames;
    private int worstSecond;
    private long slowAt;
    private long slowest;
    private long worstMore;
    private int moreSlow;

    private static final class Job {
        final String kind;
        final BooleanSupplier running;
        final Supplier<String> begins;
        final Supplier<String> ends;
        final long leastNanos;
        IntSupplier progress;
        IntFunction<String> progressText;
        int progressSeen;
        long progressAt;
        boolean ran;
        long since;

        Job(String kind, BooleanSupplier running, Supplier<String> begins, Supplier<String> ends, long leastNanos) {
            this.kind = kind;
            this.running = running;
            this.begins = begins;
            this.ends = ends;
            this.leastNanos = leastNanos;
        }
    }

    public ActivityWatch job(String kind, BooleanSupplier running, Supplier<String> begins, Supplier<String> ends) {
        jobs.add(new Job(kind, running, begins, ends, 0L));
        return this;
    }

    public ActivityWatch longJob(String kind, BooleanSupplier running, Supplier<String> ends, long leastNanos) {
        jobs.add(new Job(kind, running, null, ends, leastNanos));
        return this;
    }

    public ActivityWatch progress(IntSupplier value, IntFunction<String> text) {
        Job job = jobs.get(jobs.size() - 1);
        job.progress = value;
        job.progressText = text;
        return this;
    }

    public ActivityWatch selection(LongSupplier revision, Supplier<Collection<Integer>> selected) {
        selectionRevision = revision;
        selection = selected;
        selectionSeen = revision.getAsLong();
        return this;
    }

    public void frame() {
        if (!ActivityLog.isOn()) return;
        long now = System.nanoTime();
        frameTime(now);
        for (int i = 0; i < jobs.size(); i++) follow(jobs.get(i), now);
        followSelection(now);
    }

    private void follow(Job job, long now) {
        boolean runs = job.running.getAsBoolean();
        if (runs && !job.ran) {
            job.ran = true;
            job.since = now;
            job.progressSeen = 0;
            job.progressAt = 0L;
            if (job.begins != null) ActivityLog.add(job.kind, job.begins.get());
        }
        if (!job.ran) return;
        if (job.progress != null && (!runs || now - job.progressAt > PROGRESS_NANOS)) {
            int value = job.progress.getAsInt();
            if (value != job.progressSeen) {
                job.progressSeen = value;
                job.progressAt = now;
                if (value > 0) ActivityLog.add(job.kind, "after " + seconds(now - job.since) + ": " + job.progressText.apply(value));
            }
        }
        if (runs) return;
        job.ran = false;
        long took = now - job.since;
        if (took >= job.leastNanos) ActivityLog.add(job.kind, "ended after " + seconds(took) + ": " + job.ends.get());
    }

    private void followSelection(long now) {
        long revision = selectionRevision.getAsLong();
        if (revision != selectionSeen) {
            selectionSeen = revision;
            selectionChangedAt = now;
        } else if (selectionChangedAt != 0L && now - selectionChangedAt > REST_NANOS) {
            selectionChangedAt = 0L;
            ActivityLog.add("select", spans(selection.get()));
        }
    }

    static String spans(Collection<Integer> sortedPaths) {
        if (sortedPaths.isEmpty()) return "nothing selected";
        StringBuilder text = new StringBuilder();
        int first = -1;
        int last = -1;
        int count = 0;
        for (int path : sortedPaths) {
            if (path == last + 1 && first >= 0) {
                last = path;
                continue;
            }
            if (first >= 0 && count++ < MOST_SPANS) append(text, first, last);
            first = path;
            last = path;
        }
        if (count++ < MOST_SPANS) append(text, first, last);
        if (count > MOST_SPANS) text.append(" and ").append(count - MOST_SPANS).append(" more spans");
        return sortedPaths.size() == 1 ? text.toString() : text + " (" + TasDiff.ticks(sortedPaths.size()) + ")";
    }

    private static void append(StringBuilder text, int first, int last) {
        text.append(text.length() == 0 ? "" : ", ").append(first == 0 ? "Start" : "T" + first);
        if (last > first) text.append("-T").append(last);
    }

    private void frameTime(long now) {
        long took = lastFrame == 0L ? 0L : now - lastFrame;
        lastFrame = now;
        if (took > AWAY_NANOS) {
            ActivityLog.add("game", "no picture for " + seconds(took) + " (loading, paused or frozen)" + slowParts());
            restart(now);
            return;
        }
        if (took > SLOW_NANOS) {
            slowFrame(took, now);
        }
        if (moreSlow > 0 && now - slowAt > SLOW_REST_NANOS) saySlow();
        if (minuteAt == 0L) restart(now);
        minuteFrames++;
        secondFrames++;
        if (now - secondAt >= SECOND) {
            worstSecond = Math.min(worstSecond, (int) (secondFrames * (double) SECOND / (now - secondAt)));
            secondAt = now;
            secondFrames = 0;
        }
        if (now - cleaningReadAt > SECOND) readCleaning(now);
        if (now - minuteAt >= 60 * SECOND) {
            Runtime memory = Runtime.getRuntime();
            ActivityLog.add("fps", String.format(Locale.ROOT, "%.0f on average, worst second %d, memory %d of %d MB",
                    minuteFrames * (double) SECOND / (now - minuteAt), worstSecond,
                    (memory.totalMemory() - memory.freeMemory()) >> 20, memory.maxMemory() >> 20));
            restart(now);
        }
    }

    private void slowFrame(long took, long now) {
        if (slowAt != 0L && now - slowAt < SLOW_REST_NANOS && took < 2 * slowest) {
            moreSlow++;
            worstMore = Math.max(worstMore, took);
            return;
        }
        if (moreSlow > 0) saySlow();
        slowAt = now;
        slowest = took;
        ActivityLog.add("SLOW", String.format(Locale.ROOT, "one frame took %d ms%s%s", took / 1_000_000L, slowParts(), cleaned()));
    }

    private void saySlow() {
        ActivityLog.add("SLOW", String.format(Locale.ROOT, "%d more within 5 s, the slowest %d ms", moreSlow, worstMore / 1_000_000L));
        moreSlow = 0;
        worstMore = 0L;
    }

    private void restart(long now) {
        minuteAt = now;
        secondAt = now;
        minuteFrames = 0;
        secondFrames = 0;
        worstSecond = Integer.MAX_VALUE;
        readCleaning(now);
    }

    private void readCleaning(long now) {
        cleaningReadAt = now;
        cleaning = cleaningMillis();
    }

    private long cleaningMillis() {
        long all = 0L;
        for (int i = 0; i < collectors.size(); i++) all += Math.max(0L, collectors.get(i).getCollectionTime());
        return all;
    }

    private String cleaned() {
        long millis = cleaningMillis() - cleaning;
        return millis < 30L ? "" : ", memory cleaning " + millis + " ms";
    }

    private static String slowParts() {
        StringBuilder text = new StringBuilder();
        int parts = 0;
        for (Perf.Sample sample : Perf.snapshot()) {
            if (sample.callsThisFrame + sample.callsLastFrame == 0 || sample.lastNs < PART_NANOS || parts == MOST_PARTS) continue;
            parts++;
            text.append(", ").append(sample.name).append(' ').append(sample.lastNs / 1_000_000L).append(" ms");
        }
        return text.toString();
    }

    static String seconds(long nanos) {
        return String.format(Locale.ROOT, "%.1f s", nanos / 1.0e9);
    }
}
