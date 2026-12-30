package de.legoshi.parkourcalc.forge.sim;

//? if <1.12 {
/*import de.legoshi.parkourcalc.core.sim.MovingBlock;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityPiston;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.World;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;

import java.util.List;
import java.util.Map;

final class MovingPistons {

    private MovingPistons() {
    }

    static void tick(World world, Entity e, List<MovingBlock> blocks, Runnable tick) {
        try {
            for (MovingBlock b : blocks) {
                put(world, b, Blocks.piston_extension.getDefaultState());
                moving(world, b, b.before());
            }
            tick.run();
            for (MovingBlock b : blocks) {
                shove(world, e, b);
                if (b.stage < MovingBlock.STAGES - 1) {
                    moving(world, b, b.after() - 0.5F);
                } else {
                    tiles(world, b).remove(pos(b));
                    put(world, b, BlockOverridePlacer.state(b.block));
                }
            }
        } finally {
            for (MovingBlock b : blocks) tiles(world, b).remove(pos(b));
        }
    }

    private static BlockPos pos(MovingBlock b) {
        return new BlockPos(b.x, b.y, b.z);
    }

    private static Map<BlockPos, TileEntity> tiles(World world, MovingBlock b) {
        return world.getChunkFromChunkCoords(b.x >> 4, b.z >> 4).getTileEntityMap();
    }

    private static void put(World world, MovingBlock b, IBlockState state) {
        ExtendedBlockStorage section = world.getChunkFromChunkCoords(b.x >> 4, b.z >> 4).getBlockStorageArray()[b.y >> 4];
        section.set(b.x & 15, b.y & 15, b.z & 15, state);
    }

    private static void moving(World world, MovingBlock b, float progress) {
        IBlockState state = BlockOverridePlacer.state(b.block);
        NBTTagCompound tag = new NBTTagCompound();
        tag.setInteger("blockId", Block.getIdFromBlock(state.getBlock()));
        tag.setInteger("blockData", state.getBlock().getMetaFromState(state));
        tag.setInteger("facing", b.facing);
        tag.setFloat("progress", progress);
        tag.setBoolean("extending", true);
        TileEntityPiston tile = new TileEntityPiston();
        tile.readFromNBT(tag);
        tile.setWorldObj(world);
        tile.setPos(pos(b));
        tiles(world, b).put(pos(b), tile);
    }

    private static void shove(World world, Entity e, MovingBlock b) {
        IBlockState state = BlockOverridePlacer.state(b.block);
        EnumFacing way = EnumFacing.getFront(b.facing);
        AxisAlignedBB box = Blocks.piston_extension.getBoundingBox(world, pos(b), state, 1.0F - b.after(), way);
        if (box == null || !e.getEntityBoundingBox().intersectsWith(box)) return;
        if (state.getBlock() != Blocks.slime_block) {
            float far = b.shove();
            e.moveEntity(far * way.getFrontOffsetX(), far * way.getFrontOffsetY(), far * way.getFrontOffsetZ());
        } else if (way.getAxis() == EnumFacing.Axis.X) {
            e.motionX = way.getFrontOffsetX();
        } else if (way.getAxis() == EnumFacing.Axis.Y) {
            e.motionY = way.getFrontOffsetY();
        } else {
            e.motionZ = way.getFrontOffsetZ();
        }
    }
}
*///?}
