package de.legoshi.parkourcalc.core.route.model;

final class Glide {

    private static final int COLUMNS = 5;
    private static final float[] INPUTS = inputs();
    private static final float WALK = Movement189.moveSpeed(false, 0, 0);
    private static final float RUN = Movement189.moveSpeed(true, 0, 0);

    private final double cut;
    private final int sprintTicks;
    private final boolean later;
    private double[] near = new double[6 * 16];
    private double stepX, stepY, stepZ, stepUp;

    Glide(MovementRules rules) {
        cut = rules.speedCut;
        sprintTicks = rules.sprintTicks;
        later = rules.later;
    }

    private static float[] inputs() {
        float[] out = new float[32 * COLUMNS];
        for (int i = 0; i < 32; i++) {
            float strafe = axis(i, FastMovement.A, FastMovement.D);
            float forward = axis(i, FastMovement.W, FastMovement.S);
            if (i >= 16) {
                strafe *= MovementRules.SNEAK_SCALE;
                forward *= MovementRules.SNEAK_SCALE;
            }
            float pushX = strafe * MovementRules.INPUT_SCALE;
            float pushZ = forward * MovementRules.INPUT_SCALE;
            float length = pushX * pushX + pushZ * pushZ;
            out[i * COLUMNS] = strafe;
            out[i * COLUMNS + 1] = forward;
            out[i * COLUMNS + 2] = pushX;
            out[i * COLUMNS + 3] = pushZ;
            out[i * COLUMNS + 4] = length < 1.0E-4F ? 0.0F : Math.max(1.0F, (float) Math.sqrt((double) length));
        }
        return out;
    }

    private static float axis(int keys, int positive, int negative) {
        return ((keys & positive) != 0 ? 1.0F : 0.0F) - ((keys & negative) != 0 ? 1.0F : 0.0F);
    }

    boolean plays(FastPlayer p, int keys, FastWorld w) {
        boolean ground = p.onGround;
        boolean sneak = (keys & FastMovement.SNEAK) != 0;
        if (p.inWeb || p.inWater || p.lowBox || sneak && (ground || later) || w.overhanging() || w.rules().later != later) return false;
        int input = (keys & 15 | (sneak ? 16 : 0)) * COLUMNS;
        float forward = INPUTS[input + 1];
        int toggle = p.sprintToggleTimer > 0 ? p.sprintToggleTimer - 1 : 0;
        int left = p.sprintingTicksLeft > 0 && sprintTicks != 0 ? p.sprintingTicksLeft - 1 : 0;
        boolean sprinting = p.sprinting && !(left == 0 && sprintTicks != 0 && p.sprintingTicksLeft > 0);
        if (forward < 0.8F) {
            if (sprinting) left = 0;
            sprinting = false;
        } else {
            if (!sprinting) {
                if ((keys & FastMovement.SPRINT) != 0 || ground && !p.prevSneak && !(p.prevMoveForward >= 0.8F) && toggle > 0) {
                    sprinting = true;
                    left = sprintTicks;
                } else if (ground && !p.prevSneak && !(p.prevMoveForward >= 0.8F)) {
                    toggle = 7;
                }
            }
            if (sprinting && p.collidedHorizontally) {
                sprinting = false;
                left = 0;
            }
        }
        double mx = p.motionX, my = p.motionY, mz = p.motionZ;
        if (Math.abs(mx) < cut) mx = 0.0D;
        if (Math.abs(my) < cut) my = 0.0D;
        if (Math.abs(mz) < cut) mz = 0.0D;
        int wait = p.jumpTicks > 0 ? p.jumpTicks - 1 : 0;
        float yaw = p.yaw;
        if ((keys & FastMovement.JUMP) == 0) {
            wait = 0;
        } else if (ground && wait == 0) {
            my = MovementRules.JUMP_SPEED;
            if (p.jumpBoost > 0) my += (double) ((float) p.jumpBoost * 0.1F);
            if (sprinting) {
                float rad = yaw * 0.017453292F;
                mx -= (double) (Sines.sin(rad) * MovementRules.SPRINT_JUMP_PUSH);
                mz += (double) (Sines.cos(rad) * MovementRules.SPRINT_JUMP_PUSH);
            }
            wait = 10;
        }
        double minX = p.minX, minY = p.minY, minZ = p.minZ;
        double maxX = p.maxX, maxY = p.maxY, maxZ = p.maxZ;
        double posX = p.posX, posZ = p.posZ;
        float drag = MovementRules.AIR_DRAG;
        float push = p.jumpMovementFactor;
        if (ground) {
            BlockKind floor = w.at(floor(posX), floor(minY) - 1, floor(posZ));
            drag = floor.drag;
            push = floor.push * ((p.speed | p.slowness) == 0 ? sprinting ? RUN : WALK : Movement189.moveSpeed(sprinting, p.speed, p.slowness));
        }
        float length = INPUTS[input + 4];
        if (length != 0.0F) {
            float scale = length == 1.0F ? push : push / length;
            float strafe = INPUTS[input + 2] * scale;
            float ahead = INPUTS[input + 3] * scale;
            float rad = later ? yaw * 0.017453292F : yaw * (float) Math.PI / 180.0F;
            float sin = Sines.sin(rad);
            float cos = Sines.cos(rad);
            mx += (double) (strafe * cos - ahead * sin);
            mz += (double) (ahead * cos + strafe * sin);
        }
        double lowX, lowY, lowZ, highX, highY, highZ;
        boolean climbs = false;
        Room room;
        long swept;
        while (true) {
            lowX = mx < 0.0D ? minX + mx : minX;
            lowY = my < 0.0D ? minY + my : minY;
            lowZ = mz < 0.0D ? minZ + mz : minZ;
            highX = mx > 0.0D ? maxX + mx : maxX;
            highY = my > 0.0D ? maxY + my : maxY;
            highZ = mz > 0.0D ? maxZ + mz : maxZ;
            room = w.room(floor(lowX), floor(lowY), floor(lowZ));
            if (room == null) return false;
            int alongX = (int) (highX - room.x), up = (int) (highY - room.y), alongZ = (int) (highZ - room.z);
            if (alongX >= Room.WIDE || alongZ >= Room.WIDE || up > Room.ABOVE) return false;
            swept = Room.hull(alongX, up, alongZ);
            if (room.plain) break;
            if ((room.slows & swept) != 0L) return false;
            if (climbs || !room.climbs(posX, minY, posZ)) break;
            climbs = true;
            mx = Movement189.clamp(mx);
            mz = Movement189.clamp(mz);
            my = Math.max(my, sneak ? 0.0D : -MovementRules.LADDER_FALL);
        }
        double x = mx, y = my, z = mz;
        if ((room.solids & swept) != 0L) {
            double[] b = room.boxes;
            int first = -1, second = -1;
            for (int o = 0; o < b.length; o += 6) {
                long meets = Double.doubleToRawLongBits(b[o] - highX) & Double.doubleToRawLongBits(lowX - b[o + 3])
                        & Double.doubleToRawLongBits(b[o + 1] - highY) & Double.doubleToRawLongBits(lowY - b[o + 4])
                        & Double.doubleToRawLongBits(b[o + 2] - highZ) & Double.doubleToRawLongBits(lowZ - b[o + 5]);
                if (meets >= 0L) continue;
                if (first < 0) first = o;
                second = o;
            }
            if (first >= 0) {
                y = clip(b, first, second, 1, minY, maxY, lowY, highY, 0, minX, maxX, 2, minZ, maxZ, my);
                x = clip(b, first, second, 0, minX, maxX, lowX, highX, 1, minY + y, maxY + y, 2, minZ, maxZ, mx);
                z = clip(b, first, second, 2, minZ, maxZ, lowZ, highZ, 0, minX + x, maxX + x, 1, minY + y, maxY + y, mz);
                if (!(x + y + z == x + y + z)) return false;
            }
        }
        boolean stopped = mx != x || mz != z;
        boolean held = my != y;
        boolean lands = held && my < 0.0D;
        double lift = 0.0D;
        if (stopped && (ground || lands) && !walled(room.boxes, minX, minY, minZ, maxX, maxY, maxZ, mx, mz, x, z)) {
            if (!steps(room, minX, minY, minZ, maxX, maxY, maxZ, mx, mz, x, z)) return false;
            lift = stepUp;
            if (lift != 0.0D) {
                x = stepX;
                y = stepY;
                z = stepZ;
                stopped = mx != x || mz != z;
                held = my != y;
                lands = held && my < 0.0D;
            }
        }
        if (held && room.bounces != 0L) return false;
        p.prevSneak = sneak;
        p.prevMoveForward = forward;
        p.sprintToggleTimer = toggle;
        p.sprintingTicksLeft = left;
        p.sprinting = sprinting;
        p.sneaking = sneak;
        p.moveForward = forward;
        p.moveStrafe = INPUTS[input];
        p.jumpTicks = wait;
        minX += x;
        minY = minY + lift + y;
        minZ += z;
        maxX += x;
        maxZ += z;
        posX = (minX + maxX) / 2.0D;
        posZ = (minZ + maxZ) / 2.0D;
        p.minX = minX;
        p.minY = minY;
        p.minZ = minZ;
        p.maxX = maxX;
        p.maxY = maxY + lift + y;
        p.maxZ = maxZ;
        p.posX = posX;
        p.posY = minY;
        p.posZ = posZ;
        p.collidedHorizontally = stopped;
        p.collidedVertically = held;
        p.onGround = lands;
        if (lands) {
            p.fallDistance = 0.0F;
        } else {
            float fallen = climbs ? 0.0F : p.fallDistance;
            p.fallDistance = y < 0.0D ? (float) ((double) fallen - y) : fallen;
        }
        if (held) my = 0.0D;
        if (stopped) {
            if (mx != x) mx = 0.0D;
            if (mz != z) mz = 0.0D;
            if (room.climbs(posX, minY, posZ)) my = MovementRules.LADDER_CLIMB;
        }
        p.motionX = mx * (double) drag;
        p.motionY = (my - MovementRules.GRAVITY) * MovementRules.FALL_DRAG;
        p.motionZ = mz * (double) drag;
        p.jumpMovementFactor = sprinting ? MovementRules.SPRINT_AIR_PUSH : MovementRules.AIR_PUSH;
        p.medium = climbs ? Movement189.MEDIUM_LADDER : 0;
        return true;
    }

    private static boolean walled(double[] b, double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double mx, double mz, double x, double z) {
        double feet = minY + Movement189.STEP_HEIGHT;
        double fromX = x > 0.0D ? minX + x : minX, toX = x < 0.0D ? maxX + x : maxX;
        boolean heldX = mx == x, heldZ = mz == z;
        for (int o = 0; o < b.length; o += 6) {
            if (!(b[o + 1] < maxY && b[o + 4] > feet)) continue;
            if (!heldX && b[o + 2] < maxZ && b[o + 5] > minZ) heldX = (mx > 0.0D ? b[o] - maxX : b[o + 3] - minX) == x;
            if (!heldZ && b[o] < toX && b[o + 3] > fromX) heldZ = (mz > 0.0D ? b[o + 2] - maxZ : b[o + 5] - minZ) == z;
        }
        return heldX && heldZ;
    }

    private boolean steps(Room room, double minX, double minY, double minZ, double maxX, double maxY, double maxZ, double mx, double mz, double x, double z) {
        double lowX = mx < 0.0D ? minX + mx : minX, highX = mx > 0.0D ? maxX + mx : maxX;
        double lowZ = mz < 0.0D ? minZ + mz : minZ, highZ = mz > 0.0D ? maxZ + mz : maxZ;
        double highY = maxY + Movement189.STEP_HEIGHT;
        if (!room.holds(highX, highY, highZ) || room.slows(lowX, minY, lowZ, highX, highY, highZ)) return false;
        double[] from = room.layers;
        if (near.length < from.length) near = new double[2 * from.length];
        double[] b = near;
        int size = 0;
        for (int o = 0; o < from.length; o += 6) {
            if (!(from[o] < highX && from[o + 3] > lowX && from[o + 1] < highY && from[o + 4] > minY && from[o + 2] < highZ && from[o + 5] > lowZ)) continue;
            System.arraycopy(from, o, b, size, 6);
            size += 6;
        }
        int end = size - 6;
        double wide = lift(b, size, lowX, highX, lowZ, highZ, minY, maxY, Movement189.STEP_HEIGHT);
        double wideX = clip(b, 0, end, 0, minX, maxX, lowX, highX, 1, minY + wide, maxY + wide, 2, minZ, maxZ, mx);
        double wideZ = clip(b, 0, end, 2, minZ, maxZ, lowZ, highZ, 0, minX + wideX, maxX + wideX, 1, minY + wide, maxY + wide, mz);
        double up = lift(b, size, minX, maxX, minZ, maxZ, minY, maxY, Movement189.STEP_HEIGHT);
        double outX = wideX, outZ = wideZ;
        if (up != wide) {
            outX = clip(b, 0, end, 0, minX, maxX, lowX, highX, 1, minY + up, maxY + up, 2, minZ, maxZ, mx);
            outZ = clip(b, 0, end, 2, minZ, maxZ, lowZ, highZ, 0, minX + outX, maxX + outX, 1, minY + up, maxY + up, mz);
        }
        if (!(wideX + wideZ + outX + outZ == wideX + wideZ + outX + outZ)) return false;
        if (wideX * wideX + wideZ * wideZ > outX * outX + outZ * outZ) {
            outX = wideX;
            outZ = wideZ;
            up = wide;
        }
        if (x * x + z * z >= outX * outX + outZ * outZ) {
            stepUp = 0.0D;
            return true;
        }
        stepUp = up;
        stepX = outX;
        stepZ = outZ;
        stepY = lift(b, size, minX + outX, maxX + outX, minZ + outZ, maxZ + outZ, minY + up, maxY + up, -up);
        return up != 0.0D;
    }

    private static double lift(double[] boxes, int size, double minX, double maxX, double minZ, double maxZ, double min, double max, double move) {
        double d = move;
        for (int o = 0; o < size; o += 6) {
            if (!(maxX > boxes[o] && minX < boxes[o + 3] && maxZ > boxes[o + 2] && minZ < boxes[o + 5])) continue;
            if (d > 0.0D && max <= boxes[o + 1]) {
                if (boxes[o + 1] - max < d) d = boxes[o + 1] - max;
            } else if (d < 0.0D && min >= boxes[o + 4]) {
                if (boxes[o + 4] - min > d) d = boxes[o + 4] - min;
            }
        }
        return d;
    }

    private static double clip(double[] boxes, int first, int second, int axis, double min, double max, double low, double high, int a, double minA, double maxA,
                               int b, double minB, double maxB, double move) {
        double d = move;
        for (int o = first; o <= second; o += 6) {
            if (!(maxA > boxes[o + a] && minA < boxes[o + a + 3] && maxB > boxes[o + b] && minB < boxes[o + b + 3])) continue;
            double from = boxes[o + axis], to = boxes[o + axis + 3];
            if (max <= from) {
                if (d > 0.0D && from < high && from - max < d) d = from - max;
            } else if (min >= to) {
                if (d < 0.0D && to > low && to - min > d) d = to - min;
            } else {
                return Double.NaN;
            }
        }
        return d;
    }

    private static int floor(double v) {
        int i = (int) v;
        return v < (double) i ? i - 1 : i;
    }
}
