package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;

import java.util.List;
import java.util.function.BooleanSupplier;

public interface StepPresser {

    Leg press(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, HopGoal goal, int most, Guide guide, int patience, BooleanSupplier stopped);

    FastWorld[] opened(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most);

    FastWorld[] around(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most);

    RoutePresser.Pressed joined(FastPlayer start, FastWorld[] worlds, int[] keys, float[] yaws, List<Click> clicks, float pitch, boolean goesOn);

    final class Guide {
        public final int[] keys;
        public final float[] yaws;

        public Guide(int[] keys, float[] yaws) {
            this.keys = keys;
            this.yaws = yaws;
        }
    }

    final class Click {
        public final PressedBlocks blocks;
        public final int tick;

        public Click(PressedBlocks blocks, int tick) {
            this.blocks = blocks;
            this.tick = tick;
        }
    }

    final class Leg {
        public static final Leg ONLY_THROUGH = new Leg(null, null, null, null, null);

        public final int[] keys;
        public final float[] yaws;
        public final List<Click> clicks;
        public final FastPlayer player;
        public final FastWorld[] worlds;

        public Leg(int[] keys, float[] yaws, List<Click> clicks, FastPlayer player, FastWorld[] worlds) {
            this.keys = keys;
            this.yaws = yaws;
            this.clicks = clicks;
            this.player = player;
            this.worlds = worlds;
        }
    }
}
