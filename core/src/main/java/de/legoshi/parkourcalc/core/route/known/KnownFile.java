package de.legoshi.parkourcalc.core.route.known;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.zip.GZIPInputStream;
import java.util.zip.GZIPOutputStream;

final class KnownFile {

    private static final int FORMAT = 1;
    static final int MOST_LEGS = 40_000;
    private static final int MOST_HOPS = 60_000;
    private static final int MOST_TICKS = 2_000_000;
    private static final int MOST_KEYS = 500_000;
    private static final long MOST_BYTES = 64L << 20;
    static final String END = ".ways";
    private static final Map<Path, KnownFile> OPEN = new HashMap<Path, KnownFile>();

    private final Path path;
    private final Map<String, List<KnownLeg>> kept = new HashMap<String, List<KnownLeg>>();
    private final Map<String, Map<List<Object>, KnownHop>> hops = new HashMap<String, Map<List<Object>, KnownHop>>();
    private int presses;

    private KnownFile(Path path) {
        this.path = path;
    }

    static KnownFile open(Path path) {
        synchronized (OPEN) {
            Path whole = path.toAbsolutePath().normalize();
            KnownFile out = OPEN.get(whole);
            if (out == null) {
                OPEN.clear();
                out = read(whole);
                OPEN.put(whole, out);
            }
            out.begins();
            return out;
        }
    }

    static void forgets() {
        synchronized (OPEN) {
            OPEN.clear();
        }
    }

    static KnownFile read(Path path) {
        KnownFile out = new KnownFile(path);
        if (Files.isRegularFile(path)) {
            try (DataInputStream in = new DataInputStream(new BufferedInputStream(new GZIPInputStream(Files.newInputStream(path)), 1 << 16))) {
                out.reads(in);
            } catch (IOException | RuntimeException broken) {
                return new KnownFile(path);
            }
        }
        return out;
    }

    synchronized void begins() {
        presses++;
    }

    synchronized int press() {
        return presses;
    }

    List<KnownLeg> legs(String rules) {
        return kept.computeIfAbsent(rules, k -> new ArrayList<KnownLeg>());
    }

    Map<List<Object>, KnownHop> hops(String rules) {
        return hops.computeIfAbsent(rules, k -> new HashMap<List<Object>, KnownHop>());
    }

    synchronized void write() throws IOException {
        trims();
        Files.createDirectories(path.getParent());
        Path next = path.resolveSibling(path.getFileName() + ".new");
        try (DataOutputStream out = new DataOutputStream(new BufferedOutputStream(new GZIPOutputStream(Files.newOutputStream(next)), 1 << 16))) {
            writes(out);
        }
        Files.move(next, path, StandardCopyOption.REPLACE_EXISTING);
        List<File> all = new ArrayList<File>();
        File[] beside = path.getParent().toFile().listFiles((dir, name) -> name.endsWith(END));
        Collections.addAll(all, beside == null ? new File[0] : beside);
        all.sort(Comparator.comparingLong(File::lastModified).reversed());
        long bytes = 0L;
        for (File one : all) {
            bytes += one.length();
            if (bytes > MOST_BYTES && !one.toPath().equals(path)) {
                Files.deleteIfExists(one.toPath());
            }
        }
    }

    private void trims() {
        List<KnownLeg> all = kept.values().stream().flatMap(List::stream).collect(Collectors.toList());
        for (int i = all.size() - 1; i >= 0; i--) {
            KnownLeg leg = all.get(i);
            if (leg.before != null && leg.before.used < leg.used) {
                leg.before.used = leg.used;
            }
        }
        int tooOld = least(all);
        int least = Math.max(least(all.stream().map(leg -> leg.used).collect(Collectors.toList()), MOST_LEGS), tooOld);
        int same = least == tooOld && tooOld > 0 ? 0 : Math.max(0, MOST_LEGS - (int) all.stream().filter(leg -> leg.used > least).count());
        for (List<KnownLeg> legs : kept.values()) {
            Map<KnownLeg, Boolean> stays = new IdentityHashMap<KnownLeg, Boolean>();
            for (KnownLeg leg : legs) {
                if ((leg.before == null || stays.containsKey(leg.before)) && (leg.used > least || leg.used == least && same-- > 0)) {
                    stays.put(leg, true);
                }
            }
            legs.removeIf(leg -> !stays.containsKey(leg));
        }
        int last = least(hops.values().stream().flatMap(some -> some.values().stream()).map(hop -> hop.used).collect(Collectors.toList()), MOST_HOPS);
        hops.values().forEach(some -> some.values().removeIf(hop -> hop.used < last));
    }

    private static int least(List<KnownLeg> all) {
        List<KnownLeg> newest = new ArrayList<KnownLeg>(all);
        newest.sort(Comparator.comparingInt((KnownLeg leg) -> -leg.used));
        int ticks = 0;
        for (KnownLeg leg : newest) {
            ticks += leg.keys == null ? 0 : leg.keys.length;
            if (ticks > MOST_TICKS) {
                return leg.used;
            }
        }
        return 0;
    }

    private static int least(List<Integer> used, int most) {
        if (used.size() <= most) {
            return 0;
        }
        used.sort(Collections.<Integer>reverseOrder());
        return used.get(most);
    }

    private void writes(DataOutputStream out) throws IOException {
        out.writeInt(FORMAT);
        out.writeInt(presses);
        out.writeInt(kept.size());
        for (Map.Entry<String, List<KnownLeg>> all : kept.entrySet()) {
            out.writeUTF(all.getKey());
            out.writeInt(all.getValue().size());
            Map<KnownLeg, Integer> at = new IdentityHashMap<KnownLeg, Integer>();
            for (KnownLeg leg : all.getValue()) {
                out.writeInt(leg.before == null ? -1 : at.get(leg.before));
                at.put(leg, at.size());
                writes(leg, out);
            }
        }
        out.writeInt(hops.size());
        for (Map.Entry<String, Map<List<Object>, KnownHop>> all : hops.entrySet()) {
            out.writeUTF(all.getKey());
            out.writeInt(all.getValue().size());
            for (KnownHop hop : all.getValue().values()) {
                hop.write(out);
            }
        }
    }

    private static void writes(KnownLeg leg, DataOutputStream out) throws IOException {
        out.writeInt(leg.used);
        out.writeInt(leg.place.length);
        for (float value : leg.place) {
            out.writeFloat(value);
        }
        if (leg.isRoot()) {
            KnownPlayer.write(leg.rest, out);
            return;
        }
        out.writeInt(leg.keys.length);
        for (int key : leg.keys) {
            out.writeInt(key);
        }
        for (float yaw : leg.yaws) {
            out.writeFloat(yaw);
        }
        out.writeInt(leg.clicks.size());
        for (KnownClick click : leg.clicks) {
            click.write(out);
        }
        out.writeFloat(leg.x);
        out.writeFloat(leg.y);
        out.writeFloat(leg.z);
        out.writeBoolean(leg.onGround);
    }

    private void reads(DataInputStream in) throws IOException {
        if (in.readInt() != FORMAT) {
            return;
        }
        presses = in.readInt();
        for (int kinds = in.readInt(); kinds > 0; kinds--) {
            List<KnownLeg> all = legs(in.readUTF());
            for (int left = in.readInt(); left > 0; left--) {
                int before = in.readInt();
                all.add(reads(before < 0 ? null : all.get(before), in));
            }
        }
        for (int kinds = in.readInt(); kinds > 0; kinds--) {
            Map<List<Object>, KnownHop> all = hops.computeIfAbsent(in.readUTF(), k -> new HashMap<List<Object>, KnownHop>());
            for (int left = in.readInt(); left > 0; left--) {
                KnownHop hop = KnownHop.read(in);
                all.put(KnownHop.key(hop.ends, hop.doors), hop);
            }
        }
    }

    private static KnownLeg reads(KnownLeg before, DataInputStream in) throws IOException {
        int used = in.readInt();
        float[] place = floats(size(in), in);
        if (before == null) {
            return new KnownLeg(KnownPlayer.read(in), place, used);
        }
        int size = size(in);
        int[] keys = new int[size];
        for (int i = 0; i < size; i++) {
            keys[i] = in.readInt();
        }
        float[] yaws = floats(size, in);
        List<KnownClick> clicks = new ArrayList<KnownClick>();
        for (int left = in.readInt(); left > 0; left--) {
            clicks.add(KnownClick.read(in));
        }
        return new KnownLeg(before, keys, yaws, clicks, place, null, in.readFloat(), in.readFloat(), in.readFloat(), in.readBoolean(), used);
    }

    private static int size(DataInputStream in) throws IOException {
        int size = in.readInt();
        if (size < 0 || size > MOST_KEYS) {
            throw new IOException("a leg of " + size + " ticks");
        }
        return size;
    }

    private static float[] floats(int size, DataInputStream in) throws IOException {
        float[] out = new float[size];
        for (int i = 0; i < size; i++) {
            out[i] = in.readFloat();
        }
        return out;
    }
}
