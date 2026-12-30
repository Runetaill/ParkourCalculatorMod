package de.legoshi.parkourcalc.core.route.known;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;

public final class KnownHop {

    private static final int SIDES = 6;

    final float[] ends;
    final int doors;
    final int[] box;
    final long blocks;
    public final boolean never;
    public final float asked;
    volatile int used;

    KnownHop(float[] ends, int doors, int[] box, long blocks, boolean never, float asked, int used) {
        this.ends = ends;
        this.doors = doors;
        this.box = box;
        this.blocks = blocks;
        this.never = never;
        this.asked = asked;
        this.used = used;
    }

    static float[] ends(double[] from, double[] to) {
        return new float[]{(float) from[0], (float) from[1], (float) from[2], (float) to[0], (float) to[1], (float) to[2]};
    }

    static List<Object> key(float[] ends, int doors) {
        return Arrays.<Object>asList(ends[0], ends[1], ends[2], ends[3], ends[4], ends[5], doors);
    }

    boolean holds(FastWorld world) {
        return blocks(world, box) == blocks;
    }

    static long blocks(FastWorld world, int[] box) {
        long hash = 17L;
        for (int y = box[1]; y <= box[4]; y++) {
            for (int z = box[2]; z <= box[5]; z++) {
                for (int x = box[0]; x <= box[3]; x++) {
                    BlockKind kind = world.at(x, y, z);
                    hash = (hash ^ (kind == BlockKind.EMPTY ? 0 : kind.hashCode())) * 0x100000001B3L;
                    hash ^= hash >>> 29;
                }
            }
        }
        return hash;
    }

    void write(DataOutputStream out) throws IOException {
        for (float end : ends) {
            out.writeFloat(end);
        }
        out.writeInt(doors);
        for (int side : box) {
            out.writeInt(side);
        }
        out.writeLong(blocks);
        out.writeBoolean(never);
        out.writeFloat(asked);
        out.writeInt(used);
    }

    static KnownHop read(DataInputStream in) throws IOException {
        float[] ends = new float[SIDES];
        for (int i = 0; i < SIDES; i++) {
            ends[i] = in.readFloat();
        }
        int doors = in.readInt();
        int[] box = new int[SIDES];
        for (int i = 0; i < SIDES; i++) {
            box[i] = in.readInt();
        }
        return new KnownHop(ends, doors, box, in.readLong(), in.readBoolean(), in.readFloat(), in.readInt());
    }
}
