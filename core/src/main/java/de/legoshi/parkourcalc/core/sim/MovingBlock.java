package de.legoshi.parkourcalc.core.sim;

public final class MovingBlock {

    public static final int STAGES = 3;
    public static final String SLIME = "minecraft:slime";

    public final int x;
    public final int y;
    public final int z;
    public final String block;
    public final int facing;
    public final int stage;

    public MovingBlock(int x, int y, int z, String block, int facing, int stage) {
        this.x = x;
        this.y = y;
        this.z = z;
        this.block = block;
        this.facing = facing;
        this.stage = stage;
    }

    public float before() {
        return stage < STAGES - 1 ? 0.0F : 0.5F;
    }

    public float after() {
        return stage == 0 ? 0.5F : 1.0F;
    }

    public float shove() {
        return stage == STAGES - 1 ? 0.25F : 0.5625F;
    }

    @Override
    public boolean equals(Object o) {
        if (!(o instanceof MovingBlock)) return false;
        MovingBlock m = (MovingBlock) o;
        return x == m.x && y == m.y && z == m.z && facing == m.facing && stage == m.stage && block.equals(m.block);
    }

    @Override
    public int hashCode() {
        return (((x * 31 + y) * 31 + z) * 31 + stage) * 31 + block.hashCode();
    }
}
