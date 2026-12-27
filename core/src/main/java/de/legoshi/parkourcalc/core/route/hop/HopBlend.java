package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

final class HopBlend {

    private final Map<List<Object>, HopNode> all = new HashMap<List<Object>, HopNode>();

    void add(HopNode to) {
        all.merge(key(to), to, HopBlend::blend);
    }

    Collection<HopNode> nodes() {
        return all.values();
    }

    private static List<Object> key(HopNode node) {
        return Arrays.<Object>asList((float) node.y, (float) node.vy, node.slow, node.caught, node.rung, node.left);
    }

    private static HopNode blend(HopNode one, HopNode other) {
        boolean inside = other.shade.inside(one.shade);
        if (inside && one.hits == (one.hits && other.hits) && one.bumps <= other.bumps) {
            return one;
        }
        HopNode out = one.copy(inside ? one.shade : one.shade.joined(other.shade));
        out.hits = one.hits && other.hits;
        out.bumps = Math.min(one.bumps, other.bumps);
        return out;
    }
}
