package de.legoshi.parkourcalc.core.route.hop;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;

final class HopJoins {

    private static final int FEW = 16;
    private static final int MOST = 4000;
    private static final long ODD = 0x9E3779B97F4A7C15L;
    private static final long STIRS = 0xBF58476D1CE4E5B9L;
    private static final long MIXES = 0x94D049BB133111EBL;

    static final class Name {
        private long one = ODD;
        private long other = STIRS;
        private int count;

        void add(long rect) {
            one = mixed(one ^ rect, STIRS);
            other = mixed(other + rect, MIXES);
            count++;
        }

        @Override
        public boolean equals(Object name) {
            return name instanceof Name && one == ((Name) name).one && other == ((Name) name).other && count == ((Name) name).count;
        }

        @Override
        public int hashCode() {
            return (int) (one ^ other >>> 32);
        }
    }

    private final Map<Name, double[][]> known = new ConcurrentHashMap<Name, double[][]>();
    private final Map<Name, HopRects.Covers> covers = new ConcurrentHashMap<Name, HopRects.Covers>();

    void forgets() {
        known.clear();
        covers.clear();
    }

    private static long mixed(long value, long by) {
        long out = (value ^ value >>> 31) * by + ODD;
        return out ^ out >>> 29;
    }

    static long name(double[] rect) {
        long out = MIXES;
        for (int i = 0; i < 4; i++) {
            out = mixed(out ^ Double.doubleToRawLongBits(rect[i]), i % 2 == 0 ? STIRS : MIXES);
        }
        return out;
    }

    private static Name name(List<double[]> rects) {
        Name out = new Name();
        for (double[] rect : rects) {
            out.add(name(rect));
        }
        return out;
    }

    private static <T> T known(Map<Name, T> known, Name name, Supplier<T> makes) {
        if (known.size() > MOST) {
            known.clear();
        }
        return known.computeIfAbsent(name, key -> makes.get());
    }

    HopRects.Covers covers(List<double[]> rects) {
        return known(covers, name(rects), () -> new HopRects.Covers(rects));
    }

    double[][] joined(List<double[]> rects) {
        return rects.size() < FEW ? HopRects.joined(rects) : joined(name(rects), () -> rects);
    }

    double[][] joined(Name name, Supplier<List<double[]>> rects) {
        return known(known, name, () -> HopRects.joined(rects.get()));
    }
}
