package de.legoshi.parkourcalc.core.route.known;

import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

public final class KnownClick {

    public final int x, y, z;
    public final int tick;
    private final int ticks;
    private final int delay;
    private final int after;

    public KnownClick(PressedBlocks blocks, int tick) {
        this(blocks.button[0], blocks.button[1], blocks.button[2], tick, blocks.ticks, blocks.delay, blocks.after);
    }

    private KnownClick(int x, int y, int z, int tick, int ticks, int delay, int after) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.tick = tick;
        this.ticks = ticks;
        this.delay = delay;
        this.after = after;
    }

    public static KnownClick looks(int tick, float pitch) {
        return new KnownClick(0, 0, 0, tick, 0, 0, Float.floatToIntBits(pitch));
    }

    public float pitch() {
        return Float.intBitsToFloat(after);
    }

    public PressedBlocks blocks(FastWorld world) {
        int[] at = {x, y, z};
        List<PressedBlocks> all = new ArrayList<PressedBlocks>(PressedBlocks.findSwitches(world, at, at));
        all.addAll(PressedBlocks.findByHand(world, at, at));
        all.addAll(PressedBlocks.findReleases(world, at, at));
        return all.stream().filter(found -> found.ticks == ticks && found.delay == delay && found.after == after).findFirst().orElse(null);
    }

    void write(DataOutputStream out) throws IOException {
        for (int value : new int[]{x, y, z, tick, ticks, delay, after}) {
            out.writeInt(value);
        }
    }

    static KnownClick read(DataInputStream in) throws IOException {
        return new KnownClick(in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt(), in.readInt());
    }
}
