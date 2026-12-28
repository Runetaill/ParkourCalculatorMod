package de.legoshi.parkourcalc.core.route.wild;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;

import java.util.ArrayList;
import java.util.List;

public final class WildMap {

    public interface Route {
        boolean over();

        int best();

        int ends(int[] keys, float[] yaws);
    }

    public static final class Room {
        public final double minX, maxX, minZ, maxZ, y;

        public Room(double[] rect, double y) {
            this.minX = rect[0];
            this.maxX = rect[1];
            this.minZ = rect[2];
            this.maxZ = rect[3];
            this.y = y;
        }
    }

    public static final class Link {
        public final int to;
        public final Room aim;
        public final double weight;

        public Link(int to, Room aim, double weight) {
            this.to = to;
            this.aim = aim;
            this.weight = weight;
        }
    }

    public static final class Top {
        public final Room room;
        public final double left;
        public final boolean stands;
        public final boolean dips;
        public final boolean aim;
        public final List<int[]> blocks = new ArrayList<int[]>();
        public final List<Link> links = new ArrayList<Link>();

        public Top(Room room, double left, boolean stands, boolean dips, boolean aim) {
            this.room = room;
            this.left = left;
            this.stands = stands;
            this.dips = dips;
            this.aim = aim;
        }

        public boolean leads() {
            return left < Double.POSITIVE_INFINITY;
        }
    }

    public final FastWorld world;
    public final FastPlayer start;
    public final int first;
    public final List<Top> all;
    public final Route route;

    public WildMap(FastWorld world, FastPlayer start, int first, List<Top> all, Route route) {
        this.world = world;
        this.start = start;
        this.first = first;
        this.all = all;
        this.route = route;
    }
}
