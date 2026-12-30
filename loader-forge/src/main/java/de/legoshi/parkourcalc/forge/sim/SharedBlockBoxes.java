package de.legoshi.parkourcalc.forge.sim;

//? if <1.12 {
/*import de.legoshi.parkourcalc.core.sim.Hitbox;
import de.legoshi.parkourcalc.core.sim.LookedBoxes;
import net.minecraft.block.Block;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

public final class SharedBlockBoxes {

    private static final Block[] BLOCKS = {Blocks.anvil, Blocks.chest, Blocks.trapped_chest};
    private static final String[] NAMES = {"anvil", "chest", "trapped_chest"};
    private static final Hitbox UNTOUCHED = new Hitbox(0.0, 0.0, 0.0, 1.0, 1.0, 1.0);
    private static final double NEAR = 0.5;

    private SharedBlockBoxes() {
    }

    public static boolean has(Block block) {
        return block == Blocks.anvil || block == Blocks.chest || block == Blocks.trapped_chest;
    }

    public static Hitbox[] current() {
        Hitbox[] out = new Hitbox[BLOCKS.length];
        for (int i = 0; i < out.length; i++) out[i] = read(BLOCKS[i]);
        return out;
    }

    public static void put(Hitbox[] boxes) {
        for (int i = 0; i < boxes.length; i++) write(BLOCKS[i], boxes[i]);
    }

    public static LookedBoxes look(EntityPlayer p, float pitch, double reach, LookedBoxes known) {
        for (Block block : BLOCKS) write(block, UNTOUCHED);
        float headYaw = p.rotationYawHead;
        float headPitch = p.rotationPitch;
        p.rotationYawHead = p.rotationYaw;
        p.rotationPitch = pitch;
        p.rayTrace(reach, 1.0F);
        p.rotationYawHead = headYaw;
        p.rotationPitch = headPitch;
        LookedBoxes out = known.near(p.posX, p.posY, p.posZ);
        for (int i = 0; i < BLOCKS.length; i++) {
            Hitbox seen = read(BLOCKS[i]);
            if (!seen.equals(UNTOUCHED)) out = out.with(NAMES[i], seen, p.posX, p.posY, p.posZ);
        }
        return out;
    }

    public static void place(EntityPlayer p, LookedBoxes known) {
        boolean allKnown = true;
        for (int i = 0; i < BLOCKS.length; i++) {
            Hitbox box = known.get(NAMES[i]);
            if (box != null) {
                write(BLOCKS[i], box);
            } else {
                allKnown = false;
            }
        }
        if (!allKnown) placeNearest(p, known);
    }

    private static void placeNearest(EntityPlayer p, LookedBoxes known) {
        World world = p.worldObj;
        AxisAlignedBB near = p.getEntityBoundingBox().addCoord(p.motionX, p.motionY, p.motionZ).expand(NEAR, NEAR, NEAR);
        ServerChunks.load(world, MathHelper.floor_double(near.minX), MathHelper.floor_double(near.minZ), MathHelper.floor_double(near.maxX), MathHelper.floor_double(near.maxZ));
        BlockPos[] nearest = new BlockPos[BLOCKS.length];
        double[] distance = new double[BLOCKS.length];
        int fromY = Math.max(0, MathHelper.floor_double(near.minY));
        int toY = Math.min(255, MathHelper.floor_double(near.maxY));
        for (int x = MathHelper.floor_double(near.minX); x <= MathHelper.floor_double(near.maxX); x++) {
            for (int z = MathHelper.floor_double(near.minZ); z <= MathHelper.floor_double(near.maxZ); z++) {
                ExtendedBlockStorage[] column = world.getChunkFromChunkCoords(x >> 4, z >> 4).getBlockStorageArray();
                for (int y = fromY; y <= toY; y++) {
                    ExtendedBlockStorage section = column[y >> 4];
                    if (section == null) continue;
                    Block block = section.getBlockByExtId(x & 15, y & 15, z & 15);
                    if (!has(block)) continue;
                    double d = p.getDistanceSq(x + 0.5, y + 0.5, z + 0.5);
                    for (int i = 0; i < BLOCKS.length; i++) {
                        if (block != BLOCKS[i] || nearest[i] != null && distance[i] <= d) continue;
                        nearest[i] = new BlockPos(x, y, z);
                        distance[i] = d;
                    }
                }
            }
        }
        for (int i = 0; i < BLOCKS.length; i++) {
            if (nearest[i] != null && known.get(NAMES[i]) == null) BLOCKS[i].setBlockBoundsBasedOnState(world, nearest[i]);
        }
    }

    private static Hitbox read(Block b) {
        return new Hitbox(b.minX, b.minY, b.minZ, b.maxX, b.maxY, b.maxZ);
    }

    private static void write(Block b, Hitbox box) {
        b.minX = box.minX;
        b.minY = box.minY;
        b.minZ = box.minZ;
        b.maxX = box.maxX;
        b.maxY = box.maxY;
        b.maxZ = box.maxZ;
    }
}
*///?}
