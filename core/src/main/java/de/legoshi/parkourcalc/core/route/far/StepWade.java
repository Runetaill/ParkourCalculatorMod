package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.SplittableRandom;
import java.util.function.BooleanSupplier;

final class StepWade {

    private static final int LONGEST = 160;
    private static final int PARTS = 12;
    private static final int SHORTEST = 1;
    private static final int LONGEST_PART = 16;
    private static final int KEPT = 96;
    private static final int LOOKS = 32;
    private static final int VAIN = 30_000;
    private static final double FRESH = 0.05;
    private static final double SINKS = 5.0;
    private static final double OFF_GROUND = 0.05;
    private static final double LATE = 0.002;
    private static final double STAGE = 100.0;
    private static final double DEEP = 1.5;
    private static final double LEANS = 0.5;
    private static final double BESIDE = 0.35;
    private static final double BETTER = 0.01;
    private static final double WIDE = 40.0;
    private static final double APART = 0.25;
    private static final double EVEN = 0.5;
    private static final double EARLY = 0.5;
    private static final double FASTER = 0.03;
    private static final int PER_NICHE = 1;
    private static final int RUNS = FastMovement.W | FastMovement.SPRINT;
    private static final int EDGE = 1 << 30;
    private static final int ASLANT = 1 << 29;
    private static final int[] HOLDS = {EDGE, EDGE | ASLANT, EDGE | ASLANT, RUNS | FastMovement.JUMP, RUNS | FastMovement.JUMP | ASLANT, RUNS | FastMovement.JUMP | ASLANT, RUNS, RUNS | ASLANT, FastMovement.JUMP, FastMovement.S | FastMovement.JUMP, 0};

    private static final class Plan {
        private final int[] ticks = new int[PARTS];
        private final double[] turns = new double[PARTS];
        private final int[] holds = new int[PARTS];
        private final int[] leans = new int[PARTS];
        private final FastPlayer[] players = new FastPlayer[PARTS];
        private final int[] times = new int[PARTS];
        private final int[] stages = new int[PARTS];
        private final double[] misses = new double[PARTS];
        private double miss;
        private final int[] niches = new int[PARTS];
        private int nearest;
        private int niche;
        private int first;

        private Plan() {
            Arrays.setAll(players, part -> new FastPlayer());
        }

        private void takes(Plan of) {
            System.arraycopy(of.ticks, 0, ticks, 0, PARTS);
            System.arraycopy(of.turns, 0, turns, 0, PARTS);
            System.arraycopy(of.holds, 0, holds, 0, PARTS);
            System.arraycopy(of.leans, 0, leans, 0, PARTS);
        }

        private void begins(Plan of, int part) {
            first = part;
            for (int i = 0; i <= part; i++) {
                players[i].copyFrom(of.players[i]);
                times[i] = of.times[i];
                stages[i] = of.stages[i];
                misses[i] = of.misses[i];
                niches[i] = of.niches[i];
            }
        }
    }

    private final StepWorlds worlds;
    private final HopGoal[] goals;
    private final double[] heights;
    private final boolean[] dry;
    private final double[][] boxes;
    private final Movement189 movement;
    private final SplittableRandom random;
    private final int[] keys = new int[LONGEST];
    private final float[] yaws = new float[LONGEST];
    private final Plan[] best = new Plan[KEPT + 1];
    private final FastPlayer player = new FastPlayer();
    private final FastPlayer ahead = new FastPlayer();
    private final int[] passes;
    private int kept;
    private double closest = Double.MAX_VALUE;
    int flown;

    StepWade(StepWorlds worlds, List<StepLand.Node> line, long seed) {
        this.worlds = worlds;
        this.goals = line.stream().map(StepAsks::goal).toArray(HopGoal[]::new);
        this.boxes = Arrays.stream(goals).map(HopGoal::box).toArray(double[][]::new);
        this.heights = line.stream().mapToDouble(node -> node.height).toArray();
        this.dry = new boolean[goals.length];
        this.passes = new int[goals.length];
        this.movement = Movement189.on(worlds.at(0));
        this.random = new SplittableRandom(seed);
        for (int i = 0; i < dry.length; i++) {
            dry[i] = i == dry.length - 1 || line.get(i).stands();
        }
        Arrays.setAll(best, i -> new Plan());
    }

    boolean lands(FastPlayer from, int tick, BooleanSupplier over) {
        int gained = 0;
        double nearest = Double.MAX_VALUE;
        while (flown % LOOKS != 0 || !over.getAsBoolean()) {
            flown++;
            Plan plan = best[kept];
            if (kept == 0 || random.nextDouble() < FRESH) {
                for (int part = 0; part < PARTS; part++) {
                    draws(plan, part);
                }
                plan.first = 0;
                plan.players[0].copyFrom(from);
                plan.misses[0] = Double.MAX_VALUE;
            } else {
                changes(plan, best[(int) (kept * random.nextDouble() * (random.nextDouble() < EVEN ? 1.0 : random.nextDouble()))]);
            }
            if (flies(plan, tick)) {
                plan.first = 0;
                return flies(plan, tick);
            }
            keeps(plan);
            closest = Math.min(closest, best[0].miss);
            if (best[0].miss < nearest - BETTER) {
                nearest = best[0].miss;
                gained = flown;
            } else if (flown - gained > VAIN) {
                kept = 0;
                gained = flown;
                nearest = Double.MAX_VALUE;
            }
        }
        return false;
    }

    List<StepArrival> arrivals(StepArrival from, List<StepLand.Node> line) {
        List<StepArrival> out = new ArrayList<StepArrival>();
        player.copyFrom(from.player);
        StepArrival at = from;
        int now = 0;
        for (int i = 0; i < passes.length; i++) {
            int since = now;
            while (now < passes[i]) {
                worlds.tick(movement, player, from.tick + now, keys[now], yaws[now]);
                now++;
            }
            at = new StepArrival(at, line.get(i), player.copy(), Arrays.copyOfRange(keys, since, now), Arrays.copyOfRange(yaws, since, now));
            out.add(at);
        }
        return out;
    }

    private void draws(Plan plan, int part) {
        plan.ticks[part] = SHORTEST + random.nextInt(LONGEST_PART);
        plan.turns[part] = turn(WIDE);
        plan.holds[part] = HOLDS[random.nextInt(HOLDS.length)];
        plan.leans[part] = random.nextInt(3) > 0 ? 0 : random.nextBoolean() ? 1 : -1;
    }

    private double turn(double widest) {
        return widest * (random.nextDouble() + random.nextDouble() + random.nextDouble() - 1.5);
    }

    private void changes(Plan out, Plan of) {
        out.takes(of);
        int first = PARTS;
        for (int changes = 1 + random.nextInt(3); changes > 0; changes--) {
            int part = random.nextDouble() < EARLY ? random.nextInt(of.nearest + 1) : Math.max(0, of.nearest - random.nextInt(3));
            first = Math.min(first, part);
            int kind = random.nextInt(6);
            if (kind == 0) {
                draws(out, part);
            } else if (kind == 1) {
                out.ticks[part] = Math.max(1, out.ticks[part] + random.nextInt(5) - 2);
            } else if (kind == 2) {
                out.turns[part] += turn(random.nextBoolean() ? 30.0 : 6.0);
            } else if (kind == 3) {
                out.holds[part] = HOLDS[random.nextInt(HOLDS.length)];
            } else if (kind == 4) {
                out.leans[part] = random.nextInt(3) - 1;
            } else if (part + 1 < PARTS) {
                int moved = Math.max(1 - out.ticks[part], Math.min(out.ticks[part + 1] - 1, random.nextInt(9) - 4));
                out.ticks[part] += moved;
                out.ticks[part + 1] -= moved;
            }
        }
        out.begins(of, first);
    }

    private boolean flies(Plan plan, int tick) {
        player.copyFrom(plan.players[plan.first]);
        double lowest = Math.min(plan.players[0].posY, Arrays.stream(heights).min().getAsDouble()) - SINKS;
        int now = plan.times[plan.first];
        int next = plan.stages[plan.first];
        plan.miss = plan.misses[plan.first];
        plan.niche = plan.niches[plan.first];
        plan.nearest = Math.max(0, plan.first - 1);
        for (int part = plan.first; part < PARTS; part++) {
            plan.players[part].copyFrom(player);
            plan.times[part] = now;
            plan.stages[part] = next;
            plan.misses[part] = plan.miss;
            plan.niches[part] = plan.niche;
            double[] box = boxes[next];
            double heading = StepDart.heading((box[0] + box[1]) / 2.0 - player.posX, (box[2] + box[3]) / 2.0 - player.posZ);
            float yaw = (float) (plan.leans[part] == 0 ? heading + plan.turns[part] : 90.0 * Math.rint(heading / 90.0) + 45.0 * plan.leans[part] + plan.turns[part] * LEANS);
            for (int i = 0; i < plan.ticks[part]; i++) {
                if (now == LONGEST || player.posY < lowest) {
                    return false;
                }
                boolean edge = (plan.holds[part] & EDGE) != 0;
                keys[now] = edge ? RUNS | FastMovement.JUMP : plan.holds[part] & ~ASLANT;
                yaws[now] = yaw;
                if (edge && player.onGround) {
                    ahead.copyFrom(player);
                    worlds.tick(movement, ahead, tick + now, RUNS, yaw);
                    keys[now] = ahead.onGround ? RUNS : RUNS | FastMovement.JUMP;
                }
                if ((plan.holds[part] & ASLANT) != 0 && !(player.onGround && (keys[now] & FastMovement.JUMP) != 0)) {
                    keys[now] |= FastMovement.D;
                    yaws[now] -= 45.0F;
                }
                worlds.tick(movement, player, tick + now, keys[now], yaws[now]);
                now++;
                if (passes(next, tick + now)) {
                    passes[next++] = now;
                    if (next == goals.length) {
                        return true;
                    }
                    plan.niche = niche(next);
                }
                box = boxes[next];
                double off = Math.hypot(off(player.posX, box[0], box[1]), off(player.posZ, box[2], box[3])) + Math.abs(player.posY - heights[next]);
                double miss = STAGE * (goals.length - next) + off + LATE * now + (player.onGround ? 0.0 : OFF_GROUND);
                if (miss < plan.miss) {
                    plan.miss = miss;
                    plan.nearest = part;
                }
            }
        }
        return false;
    }

    private boolean passes(int next, int tick) {
        double[] box = boxes[next];
        return dry[next] ? goals[next].reached(player, worlds.at(tick)) : player.inWater && Math.max(off(player.posX, box[0], box[1]), off(player.posZ, box[2], box[3])) < BESIDE && Math.abs(player.posY - heights[next]) < DEEP;
    }

    private static double off(double at, double low, double high) {
        return Math.max(0.0, Math.max(low - at, at - high));
    }

    private int niche(int next) {
        double[] box = boxes[next];
        double x = (box[0] + box[1]) / 2.0 - player.posX, z = (box[2] + box[3]) / 2.0 - player.posZ;
        double far = Math.max(APART, Math.hypot(x, z));
        double speed = (player.motionX * x + player.motionZ * z) / far;
        return ((next * 64 + (int) (far / APART)) * 64 + (int) Math.floor(speed / FASTER) + 32) * 64 + (int) Math.floor((player.posY - heights[next]) / APART) + 32;
    }

    private void keeps(Plan plan) {
        int same = 0;
        int worst = -1;
        for (int i = 0; i < kept; i++) {
            if (best[i].niche == plan.niche) {
                same++;
                worst = i;
            }
        }
        if (same >= PER_NICHE) {
            if (plan.miss >= best[worst].miss) {
                return;
            }
            Plan out = best[worst];
            System.arraycopy(best, worst + 1, best, worst, kept - worst - 1);
            best[kept - 1] = plan;
            best[kept--] = out;
        } else if (kept == KEPT && plan.miss >= best[KEPT - 1].miss) {
            return;
        }
        int at = kept;
        while (at > 0 && best[at - 1].miss > plan.miss) {
            best[at] = best[at - 1];
            at--;
        }
        best[at] = plan;
        kept = Math.min(KEPT, kept + 1);
    }

    int reached() {
        return Math.max(0, goals.length - (int) (nearest() / STAGE));
    }

    int crossed() {
        int waters = 0;
        for (int i = 0; i < reached(); i++) {
            waters += dry[i] ? 0 : 1;
        }
        return waters;
    }

    double nearest() {
        return closest;
    }
}
