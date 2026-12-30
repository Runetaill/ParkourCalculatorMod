package de.legoshi.parkourcalc.core.route.goal;

import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;

public final class NearGoal implements RouteGoal {

    private final Vec3dCore at;
    private final double near;
    public final double rises;

    public NearGoal(double x, double y, double z, double near) {
        this(x, y, z, near, Double.NEGATIVE_INFINITY);
    }

    public NearGoal(double x, double y, double z, double near, double rises) {
        at = new Vec3dCore(x, y, z);
        this.near = near;
        this.rises = rises;
    }

    @Override
    public boolean reached(RouteProbe probe) {
        return probe.onGround && Math.abs(probe.position.x - at.x) <= near && Math.abs(probe.position.z - at.z) <= near;
    }

    @Override
    public boolean needsGround() {
        return true;
    }

    @Override
    public AABB region() {
        return new AABB(new Vec3dCore(at.x - near, at.y, at.z - near), new Vec3dCore(at.x + near, at.y, at.z + near));
    }
}
