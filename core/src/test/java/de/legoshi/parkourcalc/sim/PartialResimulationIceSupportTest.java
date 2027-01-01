package de.legoshi.parkourcalc.sim;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastSimulator;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement1204;
import de.legoshi.parkourcalc.core.route.model.Movement1213;
import de.legoshi.parkourcalc.core.route.model.Movement263;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.sim.BlockPatch;
import de.legoshi.parkourcalc.core.sim.Checkpoint;
import de.legoshi.parkourcalc.core.sim.LazyEntitySimulator;
import de.legoshi.parkourcalc.core.sim.SimulationRunner;
import de.legoshi.parkourcalc.core.sim.StartResumeState;
import de.legoshi.parkourcalc.core.sim.TickState;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;
import de.legoshi.parkourcalc.core.ui.InputData;
import de.legoshi.parkourcalc.core.ui.InputRow;
import org.junit.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class PartialResimulationIceSupportTest {

    private static final float FRICTION_DEFAULT = 0.6F;
    private static final float FRICTION_ICE = 0.98F;
    private static final float FRICTION_PACKED_ICE = 0.98F;
    private static final float FRICTION_BLUE_ICE = 0.989F;
    private static final double HALF_WIDTH = 0.3D;
    private static final double SUPPORT_EPS = 1.0E-6D;
    private static final double BELOW_FRICTION = 0.500001F;
    private static final double GRAVITY = 0.08D;

    private static final class BlockPosKey {
        final int x;
        final int y;
        final int z;

        BlockPosKey(int x, int y, int z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        BlockPosKey atY(int ny) {
            return new BlockPosKey(x, ny, z);
        }

        @Override
        public boolean equals(Object o) {
            if (this == o) return true;
            if (!(o instanceof BlockPosKey)) return false;
            BlockPosKey k = (BlockPosKey) o;
            return x == k.x && y == k.y && z == k.z;
        }

        @Override
        public int hashCode() {
            return (x * 73856093) ^ (y * 19349663) ^ (z * 83492791);
        }
    }

    private static final class SurfaceBlock {
        final boolean solid;
        final float friction;
        final float speedFactor;
        final float jumpFactor;

        SurfaceBlock(boolean solid, float friction, float speedFactor, float jumpFactor) {
            this.solid = solid;
            this.friction = friction;
            this.speedFactor = speedFactor;
            this.jumpFactor = jumpFactor;
        }

        static final SurfaceBlock AIR = new SurfaceBlock(false, FRICTION_DEFAULT, 1.0F, 1.0F);
        static final SurfaceBlock STONE = new SurfaceBlock(true, FRICTION_DEFAULT, 1.0F, 1.0F);
        static final SurfaceBlock ICE = new SurfaceBlock(true, FRICTION_ICE, 1.0F, 1.0F);
        static final SurfaceBlock PACKED_ICE = new SurfaceBlock(true, FRICTION_PACKED_ICE, 1.0F, 1.0F);
        static final SurfaceBlock BLUE_ICE = new SurfaceBlock(true, FRICTION_BLUE_ICE, 1.0F, 1.0F);
        static final SurfaceBlock SOUL_SAND = new SurfaceBlock(true, FRICTION_DEFAULT, 0.4F, 1.0F);
        static final SurfaceBlock HONEY = new SurfaceBlock(true, FRICTION_DEFAULT, 0.4F, 0.5F);
    }

    private static final class GridWorld {
        private final Map<BlockPosKey, SurfaceBlock> base = new HashMap<BlockPosKey, SurfaceBlock>();
        private final Map<BlockPosKey, SurfaceBlock> overrides = new HashMap<BlockPosKey, SurfaceBlock>();

        GridWorld fill(int x0, int y0, int z0, int x1, int y1, int z1, SurfaceBlock block) {
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        base.put(new BlockPosKey(x, y, z), block);
                    }
                }
            }
            return this;
        }

        SurfaceBlock at(int x, int y, int z) {
            BlockPosKey key = new BlockPosKey(x, y, z);
            SurfaceBlock patched = overrides.get(key);
            if (patched != null) return patched;
            SurfaceBlock b = base.get(key);
            return b != null ? b : SurfaceBlock.AIR;
        }

        SurfaceBlock at(BlockPosKey key) {
            return at(key.x, key.y, key.z);
        }

        BlockPosKey findSupportingBlock(double px, double py, double pz,
                                        double minX, double minY, double minZ,
                                        double maxX, double maxY, double maxZ) {
            int x0 = floor(minX);
            int y0 = floor(minY);
            int z0 = floor(minZ);
            int x1 = floor(maxX);
            int y1 = floor(maxY);
            int z1 = floor(maxZ);
            BlockPosKey best = null;
            double bestDist = Double.MAX_VALUE;
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        if (!at(x, y, z).solid) continue;
                        if (!overlapsFullBlock(x, y, z, minX, minY, minZ, maxX, maxY, maxZ)) continue;
                        double dx = (x + 0.5D) - px;
                        double dy = (y + 0.5D) - py;
                        double dz = (z + 0.5D) - pz;
                        double dist = dx * dx + dy * dy + dz * dz;
                        if (dist < bestDist) {
                            bestDist = dist;
                            best = new BlockPosKey(x, y, z);
                        }
                    }
                }
            }
            return best;
        }

        boolean collidesSolid(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
            int x0 = floor(minX);
            int y0 = floor(minY);
            int z0 = floor(minZ);
            int x1 = floor(maxX);
            int y1 = floor(maxY);
            int z1 = floor(maxZ);
            for (int x = x0; x <= x1; x++) {
                for (int y = y0; y <= y1; y++) {
                    for (int z = z0; z <= z1; z++) {
                        if (!at(x, y, z).solid) continue;
                        if (overlapsFullBlock(x, y, z, minX, minY, minZ, maxX, maxY, maxZ)) return true;
                    }
                }
            }
            return false;
        }

        private static boolean overlapsFullBlock(int bx, int by, int bz,
                                                 double minX, double minY, double minZ,
                                                 double maxX, double maxY, double maxZ) {
            return (bx + 1.0D) > minX && maxX > bx
                    && (by + 1.0D) > minY && maxY > by
                    && (bz + 1.0D) > minZ && maxZ > bz;
        }

        Runnable applyPatches(List<BlockPatch> patches) {
            if (patches == null || patches.isEmpty()) return null;
            final Map<BlockPosKey, SurfaceBlock> prev = new HashMap<BlockPosKey, SurfaceBlock>();
            for (BlockPatch patch : patches) {
                BlockPosKey key = new BlockPosKey(patch.x, patch.y, patch.z);
                if (!prev.containsKey(key)) prev.put(key, overrides.get(key));
                overrides.put(key, blockFromSpec(patch.block));
            }
            return new Runnable() {
                @Override
                public void run() {
                    for (Map.Entry<BlockPosKey, SurfaceBlock> e : prev.entrySet()) {
                        if (e.getValue() == null) overrides.remove(e.getKey());
                        else overrides.put(e.getKey(), e.getValue());
                    }
                }
            };
        }

        private static SurfaceBlock blockFromSpec(String spec) {
            if ("ice".equals(spec)) return SurfaceBlock.ICE;
            if ("packed_ice".equals(spec)) return SurfaceBlock.PACKED_ICE;
            if ("blue_ice".equals(spec)) return SurfaceBlock.BLUE_ICE;
            if ("stone".equals(spec)) return SurfaceBlock.STONE;
            if ("soul_sand".equals(spec)) return SurfaceBlock.SOUL_SAND;
            if ("honey_block".equals(spec)) return SurfaceBlock.HONEY;
            return SurfaceBlock.AIR;
        }
    }

    private static final class SupportEntity {
        final GridWorld world;
        final boolean restoreSupportingBlock;
        Vec3dCore startPos;
        Vec3dCore startVel;
        float startYaw;

        double x, y, z;
        double vx, vy, vz;
        float yaw;
        boolean onGround;
        BlockPosKey mainSupportingBlockPos;
        boolean onGroundNoBlocks;
        boolean sprinting;
        int noJumpDelay;
        InputRow row = new InputRow();
        double tickGroundFriction = Double.NaN;

        SupportEntity(GridWorld world, boolean restoreSupportingBlock,
                      Vec3dCore startPos, Vec3dCore startVel, float startYaw) {
            this.world = world;
            this.restoreSupportingBlock = restoreSupportingBlock;
            this.startPos = startPos;
            this.startVel = startVel;
            this.startYaw = startYaw;
            resetPlayer();
        }

        void resetPlayer() {
            x = startPos.x;
            y = startPos.y;
            z = startPos.z;
            vx = 0.0D;
            vy = 0.0D;
            vz = 0.0D;
            yaw = startYaw;
            sprinting = false;
            noJumpDelay = 0;
            onGround = false;
            mainSupportingBlockPos = null;
            onGroundNoBlocks = false;
            row = new InputRow();
            tick();
            tick();
            x = startPos.x;
            y = startPos.y;
            z = startPos.z;
            vx = startVel.x;
            vy = startVel.y;
            vz = startVel.z;
            tickGroundFriction = Double.NaN;
        }

        void setOnGround(boolean onGround) {
            this.onGround = onGround;
            checkSupportingBlock(onGround, null);
        }

        void checkSupportingBlock(boolean ground, Vec3dCore movement) {
            if (ground) {
                double minX = x - HALF_WIDTH;
                double minY = y - SUPPORT_EPS;
                double minZ = z - HALF_WIDTH;
                double maxX = x + HALF_WIDTH;
                double maxY = y;
                double maxZ = z + HALF_WIDTH;
                BlockPosKey found = world.findSupportingBlock(x, y, z, minX, minY, minZ, maxX, maxY, maxZ);
                if (found != null || onGroundNoBlocks) {
                    mainSupportingBlockPos = found;
                } else if (movement != null) {
                    found = world.findSupportingBlock(x, y, z,
                            minX - movement.x, minY, minZ - movement.z,
                            maxX - movement.x, maxY, maxZ - movement.z);
                    mainSupportingBlockPos = found;
                }
                onGroundNoBlocks = (found == null);
            } else {
                onGroundNoBlocks = false;
                mainSupportingBlockPos = null;
            }
        }

        BlockPosKey getBlockPosBelowThatAffectsMyMovement() {
            if (mainSupportingBlockPos != null) {
                return mainSupportingBlockPos.atY(floor(y - BELOW_FRICTION));
            }
            return new BlockPosKey(floor(x), floor(y - BELOW_FRICTION), floor(z));
        }

        float getBlockJumpFactor() {
            float in = world.at(floor(x), floor(y), floor(z)).jumpFactor;
            if (in != 1.0F) return in;
            return world.at(getBlockPosBelowThatAffectsMyMovement()).jumpFactor;
        }

        float getBlockSpeedFactor() {
            float in = world.at(floor(x), floor(y), floor(z)).speedFactor;
            if (in != 1.0F) return in;
            return world.at(getBlockPosBelowThatAffectsMyMovement()).speedFactor;
        }

        void tick() {
            if (noJumpDelay > 0) noJumpDelay--;
            boolean w = row.isKeyActive(InputRow.Key.W);
            boolean s = row.isKeyActive(InputRow.Key.S);
            boolean a = row.isKeyActive(InputRow.Key.A);
            boolean d = row.isKeyActive(InputRow.Key.D);
            boolean jump = row.isKeyActive(InputRow.Key.JUMP);
            boolean sprint = row.isKeyActive(InputRow.Key.SPRINT);

            double fwd = (w ? 1.0D : 0.0D) - (s ? 1.0D : 0.0D);
            double str = (a ? 1.0D : 0.0D) - (d ? 1.0D : 0.0D);
            if (!sprinting && fwd > 0.0D && sprint) sprinting = true;
            if (sprinting && fwd <= 0.0D) sprinting = false;

            if (vx * vx + vz * vz < 9.0E-6D) {
                vx = 0.0D;
                vz = 0.0D;
            }
            if (Math.abs(vy) < 0.003D) vy = 0.0D;

            if (jump) {
                if (onGround && noJumpDelay == 0) {
                    float power = 0.42F * getBlockJumpFactor();
                    vy = Math.max((double) power, vy);
                    if (sprinting) {
                        float rad = yaw * 0.017453292F;
                        vx += -Math.sin(rad) * 0.2D;
                        vz += Math.cos(rad) * 0.2D;
                    }
                    noJumpDelay = 10;
                }
            } else {
                noJumpDelay = 0;
            }

            BlockPosKey belowPos = getBlockPosBelowThatAffectsMyMovement();
            float friction = onGround ? world.at(belowPos).friction : 1.0F;
            tickGroundFriction = onGround ? (double) friction : Double.NaN;

            float baseSpeed = sprinting ? 0.13F : 0.1F;
            float accel = onGround
                    ? baseSpeed * (0.21600002F / (friction * friction * friction))
                    : (sprinting ? 0.026F : 0.02F);

            double norm = Math.sqrt(fwd * fwd + str * str);
            if (norm > 1.0E-4D) {
                double inZ = (fwd / norm) * 0.98D;
                double inX = (str / norm) * 0.98D;
                double rad = Math.toRadians(yaw);
                double sin = Math.sin(rad);
                double cos = Math.cos(rad);
                vx += (inX * cos - inZ * sin) * accel;
                vz += (inZ * cos + inX * sin) * accel;
            }

            double actualY = resolveY(vy);
            y += actualY;
            double actualX = vx;
            double actualZ = vz;
            x += actualX;
            z += actualZ;

            boolean landed = (actualY != vy) && (vy < 0.0D);
            onGround = landed;
            checkSupportingBlock(landed, new Vec3dCore(actualX, actualY, actualZ));
            if (actualY != vy) vy = 0.0D;

            float speedFactor = getBlockSpeedFactor();
            vx *= speedFactor;
            vz *= speedFactor;

            float drag = friction * 0.91F;
            vx *= drag;
            vz *= drag;
            vy = (vy - GRAVITY) * 0.98D;
        }

        private double resolveY(double dy) {
            if (dy >= 0.0D) return dy;
            double minX = x - HALF_WIDTH;
            double maxX = x + HALF_WIDTH;
            double minZ = z - HALF_WIDTH;
            double maxZ = z + HALF_WIDTH;
            double targetY = y + dy;
            double best = dy;
            int x0 = floor(minX);
            int x1 = floor(maxX);
            int z0 = floor(minZ);
            int z1 = floor(maxZ);
            int y0 = floor(targetY);
            int y1 = floor(y);
            for (int bx = x0; bx <= x1; bx++) {
                for (int by = y0; by <= y1; by++) {
                    for (int bz = z0; bz <= z1; bz++) {
                        if (!world.at(bx, by, bz).solid) continue;
                        if (!((bx + 1.0D) > minX && maxX > bx && (bz + 1.0D) > minZ && maxZ > bz)) continue;
                        double top = by + 1.0D;
                        if (top <= y + 1.0E-7D && targetY < top) {
                            double clamped = top - y;
                            if (clamped > best) best = clamped;
                        }
                    }
                }
            }
            return best;
        }

        SavedState save() {
            return new SavedState(x, y, z, vx, vy, vz, yaw, onGround,
                    mainSupportingBlockPos, onGroundNoBlocks, sprinting, noJumpDelay);
        }

        void restore(SavedState c) {
            resetPlayer();
            x = c.x;
            y = c.y;
            z = c.z;
            vx = c.vx;
            vy = c.vy;
            vz = c.vz;
            yaw = c.yaw;
            if (restoreSupportingBlock) {
                onGround = c.onGround;
                mainSupportingBlockPos = c.mainSupportingBlockPos;
                onGroundNoBlocks = c.onGroundNoBlocks;
            } else {
                setOnGround(c.onGround);
            }
            sprinting = c.sprinting;
            noJumpDelay = c.noJumpDelay;
        }
    }

    private static final class SavedState implements Checkpoint {
        final double x, y, z, vx, vy, vz;
        final float yaw;
        final boolean onGround;
        final BlockPosKey mainSupportingBlockPos;
        final boolean onGroundNoBlocks;
        final boolean sprinting;
        final int noJumpDelay;

        SavedState(double x, double y, double z, double vx, double vy, double vz, float yaw,
                   boolean onGround, BlockPosKey mainSupportingBlockPos, boolean onGroundNoBlocks,
                   boolean sprinting, int noJumpDelay) {
            this.x = x;
            this.y = y;
            this.z = z;
            this.vx = vx;
            this.vy = vy;
            this.vz = vz;
            this.yaw = yaw;
            this.onGround = onGround;
            this.mainSupportingBlockPos = mainSupportingBlockPos;
            this.onGroundNoBlocks = onGroundNoBlocks;
            this.sprinting = sprinting;
            this.noJumpDelay = noJumpDelay;
        }
    }

    private static final class SupportSimulator extends LazyEntitySimulator<SupportEntity> {
        private final GridWorld world;
        private final boolean restoreSupportingBlock;

        SupportSimulator(GridWorld world, boolean restoreSupportingBlock) {
            this.world = world;
            this.restoreSupportingBlock = restoreSupportingBlock;
        }

        @Override
        protected SupportEntity createEntity(Vec3dCore pendingStart, Vec3dCore pendingVelocity, Float pendingYaw) {
            Vec3dCore start = pendingStart != null ? pendingStart : Vec3dCore.ZERO;
            Vec3dCore vel = pendingVelocity != null ? pendingVelocity : Vec3dCore.GROUND_REST_VELOCITY;
            float yaw = pendingYaw != null ? pendingYaw : 0.0F;
            return new SupportEntity(world, restoreSupportingBlock, start, vel, yaw);
        }

        @Override
        protected void resetEntity(SupportEntity e, StartResumeState resume) {
            e.resetPlayer();
        }

        @Override
        protected StartResumeState describeResume(Checkpoint checkpoint) {
            return null;
        }

        @Override
        protected void setInput(SupportEntity e, InputRow row) {
            e.row = row;
        }

        @Override
        protected void teleportEntity(SupportEntity e, Vec3dCore pos, Vec3dCore velocity) {
            e.x = pos.x;
            e.y = pos.y;
            e.z = pos.z;
            e.vx = velocity.x;
            e.vy = velocity.y;
            e.vz = velocity.z;
        }

        @Override
        protected void applyYaw(SupportEntity e, float yaw) {
            e.yaw += yaw;
        }

        @Override
        protected void setYawAbsolute(SupportEntity e, float yaw) {
            e.yaw = yaw;
        }

        @Override
        protected void applyTickEffects(SupportEntity e, int[] effectLevels) {
        }

        @Override
        protected Runnable placeBlockPatches(SupportEntity e, List<BlockPatch> patches) {
            return world.applyPatches(patches);
        }

        @Override
        protected void tickEntity(SupportEntity e) {
            e.tick();
        }

        @Override
        protected Vec3dCore getPos(SupportEntity e) {
            return new Vec3dCore(e.x, e.y, e.z);
        }

        @Override
        protected boolean isOnGround(SupportEntity e) {
            return e.onGround;
        }

        @Override
        protected boolean isSneaking(SupportEntity e) {
            return false;
        }

        @Override
        protected boolean isSprinting(SupportEntity e) {
            return e.sprinting;
        }

        @Override
        protected float getMoveForward(SupportEntity e) {
            return Float.NaN;
        }

        @Override
        protected float getMoveStrafe(SupportEntity e) {
            return Float.NaN;
        }

        @Override
        protected boolean isWallCollision(SupportEntity e) {
            return false;
        }

        @Override
        protected Vec3dCore getVelocity(SupportEntity e) {
            return new Vec3dCore(e.vx, e.vy, e.vz);
        }

        @Override
        protected boolean isSoftCollision(SupportEntity e) {
            return false;
        }

        @Override
        protected double getCollisionAngleDegrees(SupportEntity e) {
            return Double.NaN;
        }

        @Override
        protected de.legoshi.parkourcalc.core.anglesolver.Medium getTickMedium(SupportEntity e) {
            return null;
        }

        @Override
        protected double getTickGroundFriction(SupportEntity e) {
            return e.tickGroundFriction;
        }

        @Override
        protected int getTickSoulsandCells(SupportEntity e) {
            return 0;
        }

        @Override
        protected float getYaw(SupportEntity e) {
            return e.yaw;
        }

        @Override
        protected List<Vec3dCore> getSubtickPath(SupportEntity e) {
            return Collections.emptyList();
        }

        @Override
        protected Vec3dCore getStart(SupportEntity e) {
            return e.startPos;
        }

        @Override
        protected void setStart(SupportEntity e, Vec3dCore pos) {
            e.startPos = pos;
        }

        @Override
        protected Vec3dCore getStartVel(SupportEntity e) {
            return e.startVel;
        }

        @Override
        protected void setStartVel(SupportEntity e, Vec3dCore vel) {
            e.startVel = vel;
        }

        @Override
        protected float getStartYawValue(SupportEntity e) {
            return e.startYaw;
        }

        @Override
        protected void setStartYawValue(SupportEntity e, float yaw) {
            e.startYaw = yaw;
        }

        @Override
        protected Checkpoint saveCheckpoint(SupportEntity e) {
            return e.save();
        }

        @Override
        protected void restoreCheckpoint(SupportEntity e, Checkpoint checkpoint) {
            e.restore((SavedState) checkpoint);
        }
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < (double) i ? i - 1 : i;
    }

    private static InputRow keys(InputRow.Key... keys) {
        InputRow r = new InputRow();
        for (InputRow.Key k : keys) r.setKeyActive(k, true);
        return r;
    }

    private static InputData buildSprintThenJump(int sprintTicks, int postJumpTicks) {
        InputData data = new InputData();
        for (int i = 0; i < sprintTicks; i++) {
            data.getRows().add(keys(InputRow.Key.W, InputRow.Key.SPRINT));
        }
        data.getRows().add(keys(InputRow.Key.W, InputRow.Key.SPRINT, InputRow.Key.JUMP));
        for (int i = 0; i < postJumpTicks; i++) {
            data.getRows().add(keys(InputRow.Key.W, InputRow.Key.SPRINT));
        }
        return data;
    }

    private static void assertBitIdentical(String label, List<TickState> expected, List<TickState> actual) {
        assertEquals(label + " path length", expected.size(), actual.size());
        for (int i = 0; i < expected.size(); i++) {
            TickState want = expected.get(i);
            TickState got = actual.get(i);
            assertEquals(label + " tick " + i + " pos.x",
                    Double.doubleToRawLongBits(want.position.x), Double.doubleToRawLongBits(got.position.x));
            assertEquals(label + " tick " + i + " pos.y",
                    Double.doubleToRawLongBits(want.position.y), Double.doubleToRawLongBits(got.position.y));
            assertEquals(label + " tick " + i + " pos.z",
                    Double.doubleToRawLongBits(want.position.z), Double.doubleToRawLongBits(got.position.z));
            assertEquals(label + " tick " + i + " vel.x",
                    Double.doubleToRawLongBits(want.velocity.x), Double.doubleToRawLongBits(got.velocity.x));
            assertEquals(label + " tick " + i + " vel.y",
                    Double.doubleToRawLongBits(want.velocity.y), Double.doubleToRawLongBits(got.velocity.y));
            assertEquals(label + " tick " + i + " vel.z",
                    Double.doubleToRawLongBits(want.velocity.z), Double.doubleToRawLongBits(got.velocity.z));
            assertEquals(label + " tick " + i + " onGround", want.onGround, got.onGround);
            assertEquals(label + " tick " + i + " sprinting", want.sprinting, got.sprinting);
            assertEquals(label + " tick " + i + " groundFriction",
                    Double.doubleToRawLongBits(want.groundFriction), Double.doubleToRawLongBits(got.groundFriction));
        }
    }

    private static void assertPartialMatchesFullFromEveryTick(String label, GridWorld world,
                                                              Vec3dCore startPos, InputData data) {
        SimulationRunner runner = new SimulationRunner(new SupportSimulator(world, true));
        runner.setStartPosition(startPos);
        runner.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        runner.setStartYaw(0.0F);
        List<TickState> full = new ArrayList<TickState>(runner.simulate(data));
        for (int dirty = 0; dirty < data.size(); dirty++) {
            List<TickState> partial = new ArrayList<TickState>(runner.simulateFrom(dirty, data));
            assertBitIdentical(label + " dirty=" + dirty, full, partial);
        }
        int lastRow = data.size() - 1;
        InputRow row = data.getRows().get(lastRow);
        row.setKeyActive(InputRow.Key.JUMP, !row.isKeyActive(InputRow.Key.JUMP));
        List<TickState> toggledPartial = new ArrayList<TickState>(runner.simulateFrom(lastRow, data));
        List<TickState> toggledFull = new ArrayList<TickState>(runner.simulate(data));
        assertBitIdentical(label + " toggle-off lastRow=" + lastRow, toggledFull, toggledPartial);

        row.setKeyActive(InputRow.Key.JUMP, !row.isKeyActive(InputRow.Key.JUMP));
        List<TickState> restoredPartial = new ArrayList<TickState>(runner.simulateFrom(lastRow, data));
        List<TickState> restoredFull = new ArrayList<TickState>(runner.simulate(data));
        assertBitIdentical(label + " toggle-on lastRow=" + lastRow, restoredFull, restoredPartial);
    }

    private static int findOffEdgeSprintTick(GridWorld world, Vec3dCore startPos, int maxTicks) {
        SupportEntity probe = new SupportEntity(world, true, startPos, Vec3dCore.GROUND_REST_VELOCITY, 0.0F);
        InputRow sprint = keys(InputRow.Key.W, InputRow.Key.SPRINT);
        for (int t = 1; t <= maxTicks; t++) {
            probe.row = sprint;
            probe.tick();
            BlockPosKey direct = world.findSupportingBlock(probe.x, probe.y, probe.z,
                    probe.x - HALF_WIDTH, probe.y - SUPPORT_EPS, probe.z - HALF_WIDTH,
                    probe.x + HALF_WIDTH, probe.y, probe.z + HALF_WIDTH);
            if (probe.onGround && direct == null && probe.mainSupportingBlockPos != null) {
                return t;
            }
        }
        return -1;
    }

    @Test
    public void preFixSetOnGroundDivergesOnIceLastTickJump() {
        GridWorld world = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE)
                .fill(-1, 63, 1, 1, 63, 2, SurfaceBlock.ICE);
        Vec3dCore start = new Vec3dCore(0.5D, 64.0D, 0.5D);
        int edgeTick = findOffEdgeSprintTick(world, start, 30);
        assertTrue("scenario must step off the ice edge while still grounded", edgeTick > 0);

        InputData data = buildSprintThenJump(edgeTick, 0);
        int lastRow = data.size() - 1;

        SimulationRunner buggy = new SimulationRunner(new SupportSimulator(world, false));
        buggy.setStartPosition(start);
        buggy.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        buggy.setStartYaw(0.0F);
        List<TickState> full = new ArrayList<TickState>(buggy.simulate(data));
        List<TickState> partial = new ArrayList<TickState>(buggy.simulateFrom(lastRow, data));

        TickState fullJump = full.get(full.size() - 1);
        TickState partialJump = partial.get(partial.size() - 1);
        assertEquals(FRICTION_ICE, fullJump.groundFriction, 1.0E-6D);
        assertEquals(FRICTION_DEFAULT, partialJump.groundFriction, 1.0E-6D);
        assertFalse("pre-fix partial resimulation must diverge from full run on last-tick ice jump",
                Double.doubleToRawLongBits(fullJump.position.z) == Double.doubleToRawLongBits(partialJump.position.z));
        assertTrue("position error must be substantial", Math.abs(fullJump.position.z - partialJump.position.z) > 0.05D);
    }

    @Test
    public void fixedCheckpointIsBitIdenticalAcrossIceSurfacesAndTransitions() {
        GridWorld iceEdge = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE)
                .fill(-1, 63, 1, 1, 63, 2, SurfaceBlock.ICE);
        int iceEdgeTick = findOffEdgeSprintTick(iceEdge, new Vec3dCore(0.5D, 64.0D, 0.5D), 30);
        assertTrue(iceEdgeTick > 0);
        assertPartialMatchesFullFromEveryTick("ice-last-tick-jump", iceEdge,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(iceEdgeTick, 0));
        assertPartialMatchesFullFromEveryTick("ice-to-air-arc", iceEdge,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(iceEdgeTick, 8));

        GridWorld packedIce = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE)
                .fill(-1, 63, 1, 1, 63, 2, SurfaceBlock.PACKED_ICE);
        int packedEdgeTick = findOffEdgeSprintTick(packedIce, new Vec3dCore(0.5D, 64.0D, 0.5D), 30);
        assertTrue(packedEdgeTick > 0);
        assertPartialMatchesFullFromEveryTick("packed-ice", packedIce,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(packedEdgeTick, 4));

        GridWorld blueIce = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE)
                .fill(-1, 63, 1, 1, 63, 2, SurfaceBlock.BLUE_ICE);
        int blueEdgeTick = findOffEdgeSprintTick(blueIce, new Vec3dCore(0.5D, 64.0D, 0.5D), 30);
        assertTrue(blueEdgeTick > 0);
        assertPartialMatchesFullFromEveryTick("blue-ice", blueIce,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(blueEdgeTick, 4));

        GridWorld iceToStone = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 1, SurfaceBlock.ICE)
                .fill(-1, 63, 2, 1, 63, 2, SurfaceBlock.STONE);
        int stoneEdgeTick = findOffEdgeSprintTick(iceToStone, new Vec3dCore(0.5D, 64.0D, 0.5D), 30);
        assertTrue(stoneEdgeTick > 0);
        assertPartialMatchesFullFromEveryTick("ice-to-stone", iceToStone,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(stoneEdgeTick, 4));

        GridWorld soulSand = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE)
                .fill(-1, 63, 1, 1, 63, 2, SurfaceBlock.SOUL_SAND);
        int soulEdgeTick = findOffEdgeSprintTick(soulSand, new Vec3dCore(0.5D, 64.0D, 0.5D), 40);
        assertTrue(soulEdgeTick > 0);
        assertPartialMatchesFullFromEveryTick("soul-sand", soulSand,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(soulEdgeTick, 4));

        GridWorld honey = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE)
                .fill(-1, 63, 1, 1, 63, 2, SurfaceBlock.HONEY);
        int honeyEdgeTick = findOffEdgeSprintTick(honey, new Vec3dCore(0.5D, 64.0D, 0.5D), 40);
        assertTrue(honeyEdgeTick > 0);
        assertPartialMatchesFullFromEveryTick("honey", honey,
                new Vec3dCore(0.5D, 64.0D, 0.5D), buildSprintThenJump(honeyEdgeTick, 4));
    }

    @Test
    public void blockOverrideIcePlatformMatchesFullRunFromEveryTick() {
        GridWorld world = new GridWorld()
                .fill(-1, 63, 0, 1, 63, 0, SurfaceBlock.STONE);
        InputData data = buildSprintThenJump(10, 0);
        data.getBlockOverrides().add(new BlockOverride(0, BlockOverride.NO_END, 0, 63, 1, "ice", "air"));
        data.getBlockOverrides().add(new BlockOverride(0, BlockOverride.NO_END, 0, 63, 2, "ice", "air"));

        SimulationRunner buggy = new SimulationRunner(new SupportSimulator(world, false));
        buggy.setStartPosition(new Vec3dCore(0.5D, 64.0D, 0.5D));
        buggy.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        buggy.setStartYaw(0.0F);
        List<TickState> buggyFull = new ArrayList<TickState>(buggy.simulate(data));
        List<TickState> buggyPartial = new ArrayList<TickState>(buggy.simulateFrom(data.size() - 1, data));
        assertFalse("pre-fix setOnGround fails on block-override ice when unpatched during restore",
                Double.doubleToRawLongBits(buggyFull.get(buggyFull.size() - 1).position.z)
                        == Double.doubleToRawLongBits(buggyPartial.get(buggyPartial.size() - 1).position.z));

        assertPartialMatchesFullFromEveryTick("block-override-ice", world,
                new Vec3dCore(0.5D, 64.0D, 0.5D), data);
    }

    private static FastWorld fastWorldWithRunway(BlockKind startBlock, BlockKind runwayBlock, int runwayLen) {
        FastWorld w = new FastWorld(-2, 60, -2, 3, 68, runwayLen + 6);
        w.set(0, 63, 0, startBlock);
        for (int z = 1; z <= runwayLen; z++) {
            w.set(0, 63, z, runwayBlock);
        }
        return w;
    }

    private static void verifyFastMovement(String label, FastMovement model, Vec3dCore start, InputData data) {
        SimulationRunner runner = new SimulationRunner(new FastSimulator(model));
        runner.setStartPosition(start);
        runner.setStartVelocity(Vec3dCore.GROUND_REST_VELOCITY);
        runner.setStartYaw(0.0F);
        List<TickState> full = new ArrayList<TickState>(runner.simulate(data));
        for (int dirty = 0; dirty < data.size(); dirty++) {
            List<TickState> partial = new ArrayList<TickState>(runner.simulateFrom(dirty, data));
            assertBitIdentical(label + " dirty=" + dirty, full, partial);
        }
    }

    @Test
    public void fastSimulatorsAreBitIdenticalAcrossIceTransitions() {
        double[] box = new double[] {0.0D, 0.0D, 0.0D, 1.0D, 1.0D, 1.0D};
        BlockKind stone = Movement263.kind("minecraft:stone", 0, FRICTION_DEFAULT, box, false);
        BlockKind ice = Movement263.kind("minecraft:ice", 0, FRICTION_ICE, box, false);
        BlockKind packedIce = Movement263.kind("minecraft:packed_ice", 0, FRICTION_PACKED_ICE, box, false);
        BlockKind blueIce = Movement263.kind("minecraft:blue_ice", 0, FRICTION_BLUE_ICE, box, false);
        Vec3dCore start = new Vec3dCore(0.5D, 64.0D, 0.5D);
        InputData lastTickJump = buildSprintThenJump(11, 0);
        InputData arcJump = buildSprintThenJump(11, 6);

        FastWorld iceWorld = fastWorldWithRunway(stone, ice, 2);
        FastWorld packedWorld = fastWorldWithRunway(stone, packedIce, 2);
        FastWorld blueWorld = fastWorldWithRunway(stone, blueIce, 2);
        FastWorld iceToStoneWorld = fastWorldWithRunway(ice, stone, 2);

        verifyFastMovement("26.3-ice-last-jump", new Movement263(iceWorld), start, lastTickJump);
        verifyFastMovement("26.3-ice-arc", new Movement263(iceWorld), start, arcJump);
        verifyFastMovement("26.3-packed-ice", new Movement263(packedWorld), start, arcJump);
        verifyFastMovement("26.3-blue-ice", new Movement263(blueWorld), start, arcJump);
        verifyFastMovement("26.3-ice-to-stone", new Movement263(iceToStoneWorld), start, arcJump);
        verifyFastMovement("1.21.3-ice", new Movement1213(iceWorld), start, lastTickJump);
        verifyFastMovement("1.20.4-ice", new Movement1204(iceWorld), start, lastTickJump);
    }
}
