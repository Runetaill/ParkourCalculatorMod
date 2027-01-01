package de.legoshi.parkourcalc.core.route.smooth;

import de.legoshi.parkourcalc.core.route.goal.RouteGoal;
import de.legoshi.parkourcalc.core.route.goal.RouteProbe;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.RouteCalmer.Path;
import de.legoshi.parkourcalc.core.sim.AABB;
import de.legoshi.parkourcalc.core.sim.Vec3dCore;

public final class RouteSpot implements RouteGoal {

    private static final double AIMED = 3.0e-5;
    private static final double LEVEL = 1.0e-6;

    private final FastPlayer p;

    public RouteSpot(FastPlayer p) {
        this.p = p;
    }

    @Override
    public boolean reached(RouteProbe probe) {
        return probe.onGround == p.onGround && Math.abs(probe.position.y - p.posY) <= LEVEL && Math.abs(probe.position.x - p.posX) <= Path.LOOSE && Math.abs(probe.position.z - p.posZ) <= Path.LOOSE;
    }

    @Override
    public AABB region() {
        return new AABB(new Vec3dCore(p.posX - AIMED, p.posY, p.posZ - AIMED), new Vec3dCore(p.posX + AIMED, p.posY, p.posZ + AIMED));
    }
}
