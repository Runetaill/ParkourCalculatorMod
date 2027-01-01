package de.legoshi.parkourcalc.core.anglesolver.noturn;

public final class PoolScreenAccelerator {

    public interface Factory {
        SchedulePoolScreen open(PoolScreenTables tables);

        default String describe() {
            return "GPU";
        }

        default void warmUp() {
        }
    }

    private static final int REASON_MAX_CHARS = 80;

    private static volatile Factory factory;
    private static volatile boolean enabled;
    private static volatile String lastError;
    private static volatile String lastReason;

    private PoolScreenAccelerator() {
    }

    public static void register(Factory f) {
        factory = f;
    }

    public static void setEnabled(boolean on) {
        enabled = on;
        if (!on) {
            lastError = null;
            lastReason = null;
        }
    }

    public static void warmUp() {
        Factory f = get();
        if (f != null) f.warmUp();
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static Factory get() {
        return enabled ? factory : null;
    }

    public static String lastError() {
        return lastError;
    }

    public static String status() {
        if (!enabled) return null;
        Factory f = factory;
        if (f == null) return "not available on this loader, the CPU screens";
        String reason = lastReason;
        if (reason != null) return "failed, the CPU screens (" + reason + "). The game log has the full error.";
        return f.describe();
    }

    static void fail(Throwable e) {
        e.printStackTrace();
        lastError = e.toString();
        lastReason = shortReason(e);
    }

    private static String shortReason(Throwable e) {
        String message = e.getMessage();
        String line = message == null ? "" : message.trim().split("\\R", 2)[0].trim();
        if (line.endsWith(":")) line = line.substring(0, line.length() - 1);
        if (line.isEmpty()) line = e.getClass().getSimpleName();
        return line.length() <= REASON_MAX_CHARS ? line : line.substring(0, REASON_MAX_CHARS - 3) + "...";
    }

    static SchedulePoolScreen tryOpen(PoolScreenTables tables) {
        Factory f = get();
        if (f == null || tables == null) return null;
        try {
            return f.open(tables);
        } catch (RuntimeException | LinkageError e) {
            fail(e);
            return null;
        }
    }
}
