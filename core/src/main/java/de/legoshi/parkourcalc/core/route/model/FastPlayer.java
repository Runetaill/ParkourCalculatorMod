package de.legoshi.parkourcalc.core.route.model;

public final class FastPlayer {

    private static final double SAME_HEIGHT = 1.0e-9;
    private static final double SAME = 1.0e-5;

    public double posX, posY, posZ;
    public double minX, minY, minZ, maxX, maxY, maxZ;
    public double motionX, motionY, motionZ;
    public float yaw;
    public boolean onGround;
    public boolean collidedHorizontally;
    public boolean collidedVertically;
    public boolean inWater;
    public boolean inWeb;
    public boolean sprinting;
    public boolean sneaking;
    public boolean lowBox;
    public int jumpTicks;
    public float jumpMovementFactor = 0.02F;
    public float fallDistance;
    public boolean prevSneak;
    public float prevMoveForward;
    public int sprintToggleTimer;
    public int sprintingTicksLeft;
    public int speed;
    public int slowness;
    public int jumpBoost;
    public float moveForward;
    public float moveStrafe;
    public int medium;
    public float turnCost;
    public float turnRate;
    public boolean follows;
    public float facing;

    public String describe() {
        return posX + " " + posY + " " + posZ + " v " + motionX + " " + motionY + " " + motionZ + " yaw " + yaw + " g " + onGround
                + " ch " + collidedHorizontally + " cv " + collidedVertically + " sp " + sprinting + " sn " + sneaking + " jt " + jumpTicks
                + " jmf " + jumpMovementFactor + " fd " + fallDistance + " ps " + prevSneak + " pmf " + prevMoveForward + " stt " + sprintToggleTimer
                + " stl " + sprintingTicksLeft + " amp " + speed + "/" + slowness + "/" + jumpBoost + " mv " + moveForward + "/" + moveStrafe
                + " med " + medium + " w " + inWater + "/" + inWeb + (lowBox ? " low" : "");
    }

    public String exactly() {
        return describe() + " box " + minX + " " + minY + " " + minZ + " " + maxX + " " + maxY + " " + maxZ + (follows ? " facing " + facing : "");
    }

    public double place(int axis) {
        return axis == 0 ? posX : posZ;
    }

    public double motion(int axis) {
        return axis == 0 ? motionX : motionZ;
    }

    public boolean isHeld(int axis) {
        return collidedHorizontally && motion(axis) == 0.0;
    }

    public boolean isLevelWith(FastPlayer o) {
        return onGround == o.onGround && inWater == o.inWater && Math.abs(posY - o.posY) < SAME_HEIGHT && Math.abs(motionY - o.motionY) < SAME_HEIGHT;
    }

    public boolean isAt(FastPlayer o) {
        return Math.abs(posX - o.posX) < SAME && Math.abs(posZ - o.posZ) < SAME && Math.abs(posY - o.posY) < SAME && onGround == o.onGround
                && Math.abs(motionX - o.motionX) < SAME && Math.abs(motionZ - o.motionZ) < SAME && Math.abs(motionY - o.motionY) < SAME;
    }

    public FastPlayer following() {
        follows = true;
        facing = yaw;
        return this;
    }

    public FastPlayer copy() {
        FastPlayer p = new FastPlayer();
        p.copyFrom(this);
        return p;
    }

    public void copyFrom(FastPlayer o) {
        posX = o.posX;
        posY = o.posY;
        posZ = o.posZ;
        minX = o.minX;
        minY = o.minY;
        minZ = o.minZ;
        maxX = o.maxX;
        maxY = o.maxY;
        maxZ = o.maxZ;
        motionX = o.motionX;
        motionY = o.motionY;
        motionZ = o.motionZ;
        yaw = o.yaw;
        onGround = o.onGround;
        collidedHorizontally = o.collidedHorizontally;
        collidedVertically = o.collidedVertically;
        inWater = o.inWater;
        inWeb = o.inWeb;
        sprinting = o.sprinting;
        sneaking = o.sneaking;
        lowBox = o.lowBox;
        jumpTicks = o.jumpTicks;
        jumpMovementFactor = o.jumpMovementFactor;
        fallDistance = o.fallDistance;
        prevSneak = o.prevSneak;
        prevMoveForward = o.prevMoveForward;
        sprintToggleTimer = o.sprintToggleTimer;
        sprintingTicksLeft = o.sprintingTicksLeft;
        speed = o.speed;
        slowness = o.slowness;
        jumpBoost = o.jumpBoost;
        moveForward = o.moveForward;
        moveStrafe = o.moveStrafe;
        medium = o.medium;
        turnCost = o.turnCost;
        turnRate = o.turnRate;
        follows = o.follows;
        facing = o.facing;
    }
}
