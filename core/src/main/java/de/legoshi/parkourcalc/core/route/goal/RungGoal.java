package de.legoshi.parkourcalc.core.route.goal;

import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;

public final class RungGoal implements RouteGoal {

    public final int x;
    public final int y;
    public final int z;

    public RungGoal(int x, int y, int z) {
        this.x = x;
        this.y = y;
        this.z = z;
    }

    @Override
    public boolean reached(RouteProbe probe) {
        return !probe.onGround && Math.floor(probe.position.x) == x && Math.floor(probe.position.y) == y && Math.floor(probe.position.z) == z;
    }

    @Override
    public AABB region() {
        return new AABB(new Vec3dCore(x, y, z), new Vec3dCore(x + 1.0, y + 1.0, z + 1.0));
    }
}
