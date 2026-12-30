package de.legoshi.parkourcalc.core.route.model;

import de.legoshi.parkourcalc.core.sim.MovingBlock;

public final class SlimePush {

    private final double minX, minY, minZ, maxX, maxY, maxZ;
    private final int[] way;

    SlimePush(int[] cell, int[] way, int stage) {
        double gap = 1.0D - new MovingBlock(cell[0], cell[1], cell[2], MovingBlock.SLIME, 0, stage).after();
        this.way = way;
        minX = cell[0] + (way[0] < 0 ? gap : 0.0D);
        minY = cell[1] + (way[1] < 0 ? gap : 0.0D);
        minZ = cell[2] + (way[2] < 0 ? gap : 0.0D);
        maxX = cell[0] + 1.0D - (way[0] > 0 ? gap : 0.0D);
        maxY = cell[1] + 1.0D - (way[1] > 0 ? gap : 0.0D);
        maxZ = cell[2] + 1.0D - (way[2] > 0 ? gap : 0.0D);
    }

    public boolean touches(FastPlayer p) {
        return p.maxX > minX && p.minX < maxX && p.maxY > minY && p.minY < maxY && p.maxZ > minZ && p.minZ < maxZ;
    }

    void push(FastPlayer p) {
        if (!touches(p)) {
            return;
        }
        if (way[0] != 0) {
            p.motionX = way[0];
        } else if (way[1] != 0) {
            p.motionY = way[1];
        } else {
            p.motionZ = way[2];
        }
    }
}
