package de.legoshi.parkourcalc.core.sim;

import java.util.Arrays;
import java.util.Collections;
import java.util.Map;
import java.util.TreeMap;

public final class LookedBoxes {

    public static final LookedBoxes NONE = new LookedBoxes(Collections.<String, Look>emptyMap());
    public static final double RANGE = 16.0;

    private final Map<String, Look> looks;

    private LookedBoxes(Map<String, Look> looks) {
        this.looks = looks;
    }

    public static LookedBoxes of(Map<String, double[]> values) {
        LookedBoxes out = NONE;
        if (values == null) return out;
        for (Map.Entry<String, double[]> e : values.entrySet()) {
            double[] v = e.getValue();
            if (v != null && v.length >= 9) out = out.with(e.getKey(), Hitbox.of(v), v[6], v[7], v[8]);
        }
        return out;
    }

    public Map<String, double[]> values() {
        Map<String, double[]> out = new TreeMap<>();
        for (Map.Entry<String, Look> e : looks.entrySet()) {
            Look look = e.getValue();
            double[] v = Arrays.copyOf(look.box.values(), 9);
            v[6] = look.x;
            v[7] = look.y;
            v[8] = look.z;
            out.put(e.getKey(), v);
        }
        return out;
    }

    public boolean isEmpty() {
        return looks.isEmpty();
    }

    public Hitbox get(String block) {
        Look look = looks.get(block);
        return look == null ? null : look.box;
    }

    public LookedBoxes with(String block, Hitbox box, double x, double y, double z) {
        Look look = new Look(box, x, y, z);
        if (look.equals(looks.get(block))) return this;
        Map<String, Look> next = new TreeMap<>(looks);
        next.put(block, look);
        return new LookedBoxes(next);
    }

    public LookedBoxes near(double x, double y, double z) {
        if (looks.isEmpty()) return this;
        Map<String, Look> kept = new TreeMap<>();
        for (Map.Entry<String, Look> e : looks.entrySet()) {
            if (e.getValue().isNear(x, y, z)) kept.put(e.getKey(), e.getValue());
        }
        if (kept.size() == looks.size()) return this;
        return kept.isEmpty() ? NONE : new LookedBoxes(kept);
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof LookedBoxes && looks.equals(((LookedBoxes) other).looks);
    }

    @Override
    public int hashCode() {
        return looks.hashCode();
    }

    private static final class Look {
        final Hitbox box;
        final double x, y, z;

        Look(Hitbox box, double x, double y, double z) {
            this.box = box;
            this.x = x;
            this.y = y;
            this.z = z;
        }

        boolean isNear(double px, double py, double pz) {
            double dx = px - x;
            double dy = py - y;
            double dz = pz - z;
            return dx * dx + dy * dy + dz * dz <= RANGE * RANGE;
        }

        @Override
        public boolean equals(Object other) {
            if (!(other instanceof Look)) return false;
            Look o = (Look) other;
            return x == o.x && y == o.y && z == o.z && box.equals(o.box);
        }

        @Override
        public int hashCode() {
            return Arrays.hashCode(new Object[] {box, x, y, z});
        }
    }
}
