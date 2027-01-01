package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.sim.AABB;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

final class PressFlights {

    static final class Flight {
        final int[] keys;
        final float[] yaws;
        final FastPlayer end;

        private Flight(int[] keys, float[] yaws, FastPlayer end) {
            this.keys = keys;
            this.yaws = yaws;
            this.end = end;
        }
    }

    private static final int AHEAD = FastMovement.W | FastMovement.SPRINT;
    private static final int WAYS = 16;
    private static final int LONGEST_TURN = 14;
    private static final int STEP = 2;
    private static final int NEVER = 1000;
    private static final int[] BRAKES = {NEVER, 17, 14, 11, 8};
    private static final int FEW_WAYS = 8;
    private static final int FEW_STEP = 4;
    private static final int MOST_THROWN = 40;
    private static final double EDGE = 0.15;
    private static final double LEVEL = 1.0e-6;
    private static final double DEEP = 0.5;

    private PressFlights() {
    }

    static List<Flight> onto(AABB pad, boolean through, PressWay from, int most) {
        List<Flight> out = new ArrayList<Flight>();
        double x = (pad.min.x + pad.max.x) / 2.0;
        double z = (pad.min.z + pad.max.z) / 2.0;
        double[][] aims = {{x, z}, {pad.min.x + EDGE, z}, {pad.max.x - EDGE, z}, {x, pad.min.z + EDGE}, {x, pad.max.z - EDGE}};
        for (double[] aim : aims) {
            for (int brake : BRAKES) {
                adds(out, pad, through, from, aim, 0.0F, 0, brake, most);
                for (int way = 0; way < WAYS; way++) {
                    for (int turn = STEP; turn <= LONGEST_TURN; turn += STEP) {
                        adds(out, pad, through, from, aim, way * 360.0F / WAYS, turn, brake, most);
                    }
                }
            }
        }
        return out;
    }

    static boolean reaches(AABB pad, boolean through, FastPlayer thrown, FastWorld world) {
        double[] aim = {(pad.min.x + pad.max.x) / 2.0, (pad.min.z + pad.max.z) / 2.0};
        FastWorld[] worlds = {world};
        for (int way = 0; way < FEW_WAYS; way++) {
            for (int turn = way == 0 ? 0 : FEW_STEP; turn <= FEW_STEP * 2; turn += FEW_STEP) {
                if (fly(pad, through, thrown, worlds, aim, way * 360.0F / FEW_WAYS, turn, NEVER, MOST_THROWN) != null) {
                    return true;
                }
            }
        }
        return false;
    }

    private static void adds(List<Flight> out, AABB pad, boolean through, PressWay from, double[] aim, float first, int turn, int brake, int most) {
        Flight flight = fly(pad, through, from.player, from.worlds, aim, first, turn, brake, most);
        if (flight != null) {
            out.add(flight);
        }
    }

    private static Flight fly(AABB pad, boolean through, FastPlayer from, FastWorld[] worlds, double[] aim, float first, int turn, int brake, int most) {
        FastPlayer p = from.copy();
        Movement189 movement = Movement189.on(worlds[0]);
        int[] keys = new int[most];
        float[] yaws = new float[most];
        float yaw = first;
        for (int t = 0; t < most; t++) {
            if (t >= turn && t <= brake) {
                yaw = (float) Math.toDegrees(Math.atan2(p.posX - aim[0], aim[1] - p.posZ)) + (t == brake ? 180.0F : 0.0F);
            }
            keys[t] = AHEAD | (p.onGround ? FastMovement.JUMP : 0);
            yaws[t] = p.yaw = FacingTurn.follow(p.yaw, yaw);
            movement.world(ModelReplay.at(worlds, t));
            movement.tick(p, keys[t]);
            if (through && inside(pad, p)) {
                return new Flight(Arrays.copyOf(keys, t + 1), Arrays.copyOf(yaws, t + 1), p);
            }
            if (p.onGround || p.motionY < 0.0 && p.posY < pad.min.y - DEEP) {
                boolean lands = !through && p.onGround && Math.abs(p.posY - pad.min.y) < LEVEL && p.posX >= pad.min.x && p.posX <= pad.max.x && p.posZ >= pad.min.z && p.posZ <= pad.max.z;
                return lands ? new Flight(Arrays.copyOf(keys, t + 1), Arrays.copyOf(yaws, t + 1), p) : null;
            }
        }
        return null;
    }

    private static boolean inside(AABB pad, FastPlayer p) {
        return p.posX > pad.min.x && p.posX < pad.max.x && p.posY > pad.min.y && p.posY < pad.max.y && p.posZ > pad.min.z && p.posZ < pad.max.z;
    }
}
