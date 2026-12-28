package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeldViews;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.model.PistonMove;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

public final class ClickViews implements HeldViews {

    private static final class Click {
        final int tick;
        final int[] at;
        final FastWorld[] seen;
        final float yaw;
        final double pitch;
        private final boolean places;
        private final boolean follows;
        private final double still;

        Click(int tick, int[] at, FastWorld[] seen, float yaw, double pitch, boolean places, boolean follows, double still) {
            this.tick = tick;
            this.at = at;
            this.seen = seen;
            this.yaw = yaw;
            this.pitch = pitch;
            this.places = places;
            this.follows = follows;
            this.still = still;
        }

        double pitch(FastPlayer p, float before, float now) {
            if (tick == 0) {
                return Math.abs(FacingTurn.least(now - yaw)) <= STILL ? pitch : Double.NaN;
            }
            if (places && Math.floorMod(Math.round(now / 90.0F) - Math.round(yaw / 90.0F), 4) != 0) {
                return Double.NaN;
            }
            float from = follows ? before : now;
            if (hits(p, from, now, pitch)) {
                return pitch;
            }
            double other = ButtonRay.pitch(seen[0], p, at, from, now);
            return !places && seen.length == 1 || hits(p, from, now, other) ? other : Double.NaN;
        }

        private boolean hits(FastPlayer p, float before, float now, double pitch) {
            return Arrays.stream(seen).allMatch(world -> ClickViews.hits(world, p, before, now, pitch, at, places, still));
        }
    }

    private static final double EDGE = 0.2;
    private static final double GAP = 1.5;
    private static final double STEP = 0.02;
    private static final double STILL = 0.1;
    private static final int REACH = 60;

    private final List<Click> clicks = new ArrayList<Click>();
    private final FastWorld[] moving;
    private LateBlocks late;

    ClickViews(List<PressWay.Press> done) {
        moving = null;
        for (PressWay.Press p : done) {
            clicks.add(new Click(p.click, p.blocks.button, new FastWorld[]{p.seen}, 0.0F, Double.NaN, false, true, STILL));
        }
    }

    public ClickViews(FastWorld[] moving) {
        this.moving = moving;
    }

    public boolean add(FastWorld[] seen, FastPlayer from, int tick, boolean right, float before, float now, double pitch) {
        int[] best = null;
        boolean places = true;
        for (FastWorld world : seen) {
            int[] at = ButtonRay.first(world, from, now, pitch);
            if (at != null && places) {
                boolean reacts = !right || PressedBlocks.isClicked(world.at(at[0], at[1], at[2]));
                best = best == null || reacts ? at : best;
                places = !reacts;
            }
        }
        if (best == null) {
            return false;
        }
        int[] at = best;
        boolean placed = places;
        FastWorld[] held = Arrays.stream(seen).filter(world -> placed ? Arrays.equals(ButtonRay.first(world, from, now, pitch), at) : ButtonRay.hits(world, from, now, pitch, at)).toArray(FastWorld[]::new);
        if (held.length == 0) {
            return false;
        }
        double still = Arrays.stream(held).allMatch(world -> hits(world, from, now, now, pitch, at, placed, STILL)) ? STILL : 0.0;
        boolean follows = Arrays.stream(held).allMatch(world -> hits(world, from, before, now, pitch, at, placed, still));
        clicks.add(new Click(tick, at, held, now, pitch, places, follows, still));
        return true;
    }

    private static boolean hits(FastWorld world, FastPlayer p, float before, float now, double pitch, int[] at, boolean places, double still) {
        for (float yaw : before == now ? new float[]{now} : new float[]{before, now}) {
            for (int side = -1; side <= 1; side += 2) {
                float off = (float) (yaw + side * still);
                if (places ? !Arrays.equals(ButtonRay.first(world, p, off, pitch), at) : !ButtonRay.hits(world, p, off, pitch, at)) {
                    return false;
                }
            }
        }
        return true;
    }

    @Override
    public int[] ticks() {
        return clicks.stream().mapToInt(click -> click.tick).toArray();
    }

    public double[] pitches(FastPlayer[] states, float[] yaws) {
        return clicks.stream().mapToDouble(click -> click.pitch(states[click.tick], click.tick == 0 ? states[0].yaw : yaws[click.tick - 1], yaws[click.tick])).toArray();
    }

    @Override
    public boolean holds(int[] keys, FastPlayer[] states, float[] yaws) {
        for (int t = 0; moving != null && t + 1 < states.length; t++) {
            if (PistonMove.touches(moving[Math.min(t, moving.length - 1)], states[t], states[t + 1])) {
                return false;
            }
        }
        double[] pitches = pitches(states, yaws);
        return Arrays.stream(pitches).noneMatch(Double::isNaN) && survives(keys, states, yaws, pitches);
    }

    public void keeps(LateBlocks blocks, int[] keys, FastPlayer[] states, float[] yaws, double[] pitches) {
        blocks.keep(keys, states, yaws, played -> sees(played, yaws, pitches));
        late = blocks;
    }

    public boolean survives(int[] keys, FastPlayer[] states, float[] yaws, double[] pitches) {
        return late == null || late.survives(keys, states, yaws, played -> sees(played, yaws, pitches));
    }

    private boolean sees(FastPlayer[] states, float[] yaws, double[] pitches) {
        for (int i = 0; i < pitches.length; i++) {
            Click click = clicks.get(i);
            float now = yaws[click.tick];
            if (click.tick > 0 && !click.hits(states[click.tick], click.follows ? yaws[click.tick - 1] : now, now, pitches[i])) {
                return false;
            }
        }
        return true;
    }

    @Override
    public void aims(double[][] looks, FastPlayer[] states, float[] yaws) {
        for (Click click : clicks) {
            if (click.tick == 0) {
                looks[0] = new double[]{click.yaw - STILL / 2.0, click.yaw + STILL / 2.0};
                continue;
            }
            double[] seen = PressLook.seen(click.seen[0], states[click.tick], click.at);
            for (int t = click.follows ? click.tick - 1 : click.tick; t <= click.tick && seen.length > 0; t++) {
                looks[t] = around(seen, yaws[t]);
            }
        }
    }

    @Override
    public double[][] spots(FastPlayer[] states) {
        return clicks.stream().map(click -> spot(click, states[click.tick])).toArray(double[][]::new);
    }

    private static double[] spot(Click click, FastPlayer from) {
        double[] out = {from.posX, from.posX, from.posZ, from.posZ};
        Movement189 movement = Movement189.on(click.seen[0]);
        FastPlayer at = from.copy();
        for (int side = 0; side < 4; side++) {
            for (int i = 1; i <= REACH; i++) {
                double off = (side % 2 == 0 ? -i : i) * STEP;
                movement.setPosition(at, from.posX + (side < 2 ? off : 0.0), from.posY, from.posZ + (side < 2 ? 0.0 : off));
                if (!PressLook.isSeen(click.seen[0], at, click.at)) {
                    break;
                }
                out[side] = side < 2 ? at.posX : at.posZ;
            }
        }
        return out;
    }

    private static double[] around(double[] seen, double yaw) {
        int low = 0;
        for (int i = 1; i < seen.length; i++) {
            low = Math.abs(FacingTurn.least(seen[i] - yaw)) < Math.abs(FacingTurn.least(seen[low] - yaw)) ? i : low;
        }
        int high = low;
        while (low > 0 && seen[low] - seen[low - 1] < GAP) {
            low--;
        }
        while (high + 1 < seen.length && seen[high + 1] - seen[high] < GAP) {
            high++;
        }
        double edge = high > low ? EDGE : 0.0;
        return new double[]{seen[low] + edge, seen[high] - edge};
    }
}
