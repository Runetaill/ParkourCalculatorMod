package de.legoshi.parkourcalc.core.route.known;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

public final class KnownWays {

    private static final int AROUND = 3;
    private static final int MOST_NAME = 60;
    private static final String FOLDER = ".routes";
    private static final float[] NOWHERE = {-1.0F, 0.0F, 0.0F, 0.0F, 0.0F};

    private final KnownFile file;
    private final String rules;
    private final int press;

    private KnownWays(KnownFile file, String rules) {
        this.file = file;
        this.rules = rules;
        this.press = file.press();
    }

    public static Path file(Path saves, String world) {
        String readable = world.replaceAll("[^A-Za-z0-9._-]+", "_");
        String name = readable.substring(0, Math.min(MOST_NAME, readable.length())) + "-" + Integer.toHexString(world.hashCode());
        return saves.toAbsolutePath().resolve(FOLDER).resolve(name + KnownFile.END);
    }

    public static KnownWays open(Path path, FastWorld world, FastPlayer player) {
        return new KnownWays(KnownFile.open(path), world.rules().version + "/" + player.speed + "/" + player.slowness + "/" + player.jumpBoost);
    }

    public List<KnownLeg> all() {
        synchronized (file) {
            return new ArrayList<KnownLeg>(file.legs(rules));
        }
    }

    public KnownLeg root(FastPlayer start, float[] place) {
        synchronized (file) {
            for (KnownLeg leg : file.legs(rules)) {
                if (leg.isRoot() && leg.isAt(start)) {
                    leg.used = press;
                    leg.place = leg.place[0] < 0.0F ? place : leg.place;
                    return leg;
                }
            }
            KnownLeg out = new KnownLeg(start, place, press);
            file.legs(rules).add(out);
            return out;
        }
    }

    public KnownLeg after(KnownLeg before, int[] keys, float[] yaws, List<KnownClick> clicks, FastPlayer end, float[] place) {
        KnownLeg out = new KnownLeg(before, keys, yaws, clicks, place, null, (float) end.posX, (float) end.posY, (float) end.posZ, end.onGround, press);
        synchronized (file) {
            file.legs(rules).add(out);
        }
        return out;
    }

    public List<KnownLeg> wholes(FastPlayer start) {
        List<KnownLeg> out = new ArrayList<KnownLeg>();
        for (KnownLeg leg : all()) {
            if (leg.isWhole() && leg.before.isAt(start)) {
                out.add(leg);
            }
        }
        out.sort(Comparator.comparingInt(leg -> leg.keys.length));
        return out;
    }

    public void whole(FastPlayer start, int[] keys, float[] yaws, List<KnownClick> clicks, FastPlayer end) {
        for (KnownLeg leg : wholes(start)) {
            if (leg.clicks.isEmpty() != clicks.isEmpty() || Math.floor(leg.x) != Math.floor(end.posX) || Math.floor(leg.z) != Math.floor(end.posZ) || Math.abs(leg.y - end.posY) > 0.5) {
                continue;
            }
            if (leg.keys.length <= keys.length) {
                uses(leg);
                return;
            }
            synchronized (file) {
                file.legs(rules).remove(leg);
            }
        }
        uses(after(root(start, NOWHERE), keys, yaws, clicks, end, NOWHERE));
    }

    public void uses(KnownLeg leg) {
        for (KnownLeg at = leg; at != null && at.used < press; at = at.before) {
            at.used = press;
        }
    }

    public void says(FastWorld world, double[] from, double[] to, int doors, boolean never, double asked) {
        says(world, from, to, doors, box(Arrays.asList(from, to)), never, asked);
    }

    public static int[] box(List<double[]> places) {
        int[] out = new int[6];
        for (int side = 0; side < 3; side++) {
            int at = side;
            out[side] = (int) Math.floor(places.stream().mapToDouble(place -> place[at]).min().orElse(0.0)) - AROUND;
            out[side + 3] = (int) Math.floor(places.stream().mapToDouble(place -> place[at]).max().orElse(0.0)) + AROUND;
        }
        return out;
    }

    public void says(FastWorld world, double[] from, double[] to, int doors, int[] box, boolean never, double asked) {
        float[] ends = KnownHop.ends(from, to);
        KnownHop hop = new KnownHop(ends, doors, box, KnownHop.blocks(world, box), never, (float) asked, press);
        synchronized (file) {
            file.hops(rules).put(KnownHop.key(ends, doors), hop);
        }
    }

    public static long blocks(FastWorld world, int[] box) {
        return KnownHop.blocks(world, box);
    }

    public KnownHop hop(FastWorld world, double[] from, double[] to, int doors) {
        KnownHop hop;
        synchronized (file) {
            hop = file.hops(rules).get(KnownHop.key(KnownHop.ends(from, to), doors));
        }
        if (hop == null || !hop.holds(world)) {
            return null;
        }
        hop.used = press;
        return hop;
    }

    public Set<List<Float>> begins() {
        Set<List<Float>> out = new HashSet<List<Float>>();
        synchronized (file) {
            file.hops(rules).values().forEach(hop -> out.add(begin(hop.ends[0], hop.ends[1], hop.ends[2])));
        }
        return out;
    }

    public static List<Float> begin(double x, double y, double z) {
        return Arrays.asList((float) x, (float) y, (float) z);
    }

    public boolean shut(FastWorld world, double[] from, double[] to) {
        KnownHop hop = hop(world, from, to, 0);
        return hop != null && hop.never;
    }

    public void write() throws IOException {
        file.write();
    }
}
