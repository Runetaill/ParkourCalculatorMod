package de.legoshi.parkourcalc.core.route.known;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;

final class KnownPlayer {

    private KnownPlayer() {
    }

    static void write(FastPlayer p, DataOutputStream out) throws IOException {
        for (double value : new double[]{p.posX, p.posY, p.posZ, p.minX, p.minY, p.minZ, p.maxX, p.maxY, p.maxZ, p.motionX, p.motionY, p.motionZ}) {
            out.writeDouble(value);
        }
        for (float value : new float[]{p.yaw, p.jumpMovementFactor, p.fallDistance, p.prevMoveForward, p.moveForward, p.moveStrafe, p.turnCost, p.turnRate, p.facing}) {
            out.writeFloat(value);
        }
        for (int value : new int[]{p.jumpTicks, p.sprintToggleTimer, p.sprintingTicksLeft, p.speed, p.slowness, p.jumpBoost, p.medium}) {
            out.writeInt(value);
        }
        for (boolean value : new boolean[]{p.onGround, p.collidedHorizontally, p.collidedVertically, p.inWater, p.inWeb, p.sprinting, p.sneaking, p.lowBox, p.prevSneak, p.follows}) {
            out.writeBoolean(value);
        }
    }

    static FastPlayer read(DataInputStream in) throws IOException {
        FastPlayer p = new FastPlayer();
        p.posX = in.readDouble();
        p.posY = in.readDouble();
        p.posZ = in.readDouble();
        p.minX = in.readDouble();
        p.minY = in.readDouble();
        p.minZ = in.readDouble();
        p.maxX = in.readDouble();
        p.maxY = in.readDouble();
        p.maxZ = in.readDouble();
        p.motionX = in.readDouble();
        p.motionY = in.readDouble();
        p.motionZ = in.readDouble();
        p.yaw = in.readFloat();
        p.jumpMovementFactor = in.readFloat();
        p.fallDistance = in.readFloat();
        p.prevMoveForward = in.readFloat();
        p.moveForward = in.readFloat();
        p.moveStrafe = in.readFloat();
        p.turnCost = in.readFloat();
        p.turnRate = in.readFloat();
        p.facing = in.readFloat();
        p.jumpTicks = in.readInt();
        p.sprintToggleTimer = in.readInt();
        p.sprintingTicksLeft = in.readInt();
        p.speed = in.readInt();
        p.slowness = in.readInt();
        p.jumpBoost = in.readInt();
        p.medium = in.readInt();
        p.onGround = in.readBoolean();
        p.collidedHorizontally = in.readBoolean();
        p.collidedVertically = in.readBoolean();
        p.inWater = in.readBoolean();
        p.inWeb = in.readBoolean();
        p.sprinting = in.readBoolean();
        p.sneaking = in.readBoolean();
        p.lowBox = in.readBoolean();
        p.prevSneak = in.readBoolean();
        p.follows = in.readBoolean();
        return p;
    }
}
