package de.legoshi.parkourcalc.core.activity;

import de.legoshi.parkourcalc.core.sim.Vec3dCore;

import java.util.Locale;

public final class ReplayCheck {

    private static final double OFF = 0.01;

    private int firstOff;
    private int stopTick;
    private int lastTick;
    private double lastOff;

    public void begin(int stopTick) {
        this.stopTick = stopTick;
        firstOff = 0;
        lastTick = 0;
        lastOff = 0.0;
    }

    public void at(int tick, Vec3dCore real, Vec3dCore planned) {
        if (tick >= stopTick && lastTick == tick) return;
        lastTick = tick;
        if (real == null || planned == null) return;
        Vec3dCore off = real.sub(planned);
        lastOff = Math.sqrt(off.x * off.x + off.y * off.y + off.z * off.z);
        if (firstOff == 0 && lastOff > OFF) firstOff = tick;
    }

    public String result() {
        String text = (lastTick >= stopTick ? "played to its end" : "stopped") + " at T" + lastTick;
        if (firstOff == 0) return text + ", on the predicted path";
        return text + String.format(Locale.ROOT, ", LEFT the predicted path at T%d, %.3fb off at the end", firstOff, lastOff);
    }
}
