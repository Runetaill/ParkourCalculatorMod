package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

final class StepFresh {

    private static final int RUNS = 96;
    private static final int SHORTEST = 2;
    private static final int LONGEST = 14;
    private static final int IN_AIR = 14;
    private static final float ASIDE = 40.0F;
    private static final double SLOWEST = 0.1;
    private static final double FELL = 0.6;
    private static final double FASTER = 8.0;

    private static final class Run {
        private final StepArrival made;
        private final double worth;

        private Run(StepArrival made, double worth) {
            this.made = made;
            this.worth = worth;
        }
    }

    private final StepBoard board;
    private final Random random = new Random(7L);

    StepFresh(StepBoard board) {
        this.board = board;
    }

    static boolean asks(StepMap.Step step) {
        return step.from.stands() && !step.from.slime && step.springs.isEmpty() && step.doors.isEmpty() && !step.swims && !step.beside && (step.to.stands() || step.to.aim) && step.to.height >= step.from.height;
    }

    void search(StepSearch steps, StepArrival from, StepMap.Step step) {
        int slot = board.slot(step);
        StepArrival made = null;
        try {
            made = makes(from, step);
        } finally {
            synchronized (board) {
                from.notes().busy.remove(slot);
                if (made != null) {
                    made.notes().busy.add(slot);
                }
                board.notifyAll();
            }
        }
        if (made != null) {
            steps.search(made, step);
        }
    }

    private StepArrival makes(StepArrival from, StepMap.Step step) {
        List<Run> runs = new ArrayList<Run>();
        List<StepArrival> bases = board.standing(step.from);
        for (int i = 0; i < RUNS && !bases.isEmpty() && !board.task.over(); i++) {
            Run run = runs(bases.get(i % bases.size()), step);
            if (run != null) {
                runs.add(run);
            }
        }
        runs.sort(Comparator.comparingDouble((Run run) -> -run.worth));
        for (Run run : runs) {
            run.made.further = true;
            if (board.takes(run.made)) {
                return run.made;
            }
        }
        return null;
    }

    private Run runs(StepArrival from, StepMap.Step step) {
        int ticks;
        int jumps;
        float yaw;
        synchronized (random) {
            ticks = SHORTEST + random.nextInt(LONGEST - SHORTEST);
            jumps = random.nextInt(3) == 0 ? -1 : random.nextInt(ticks);
            yaw = (float) Math.toDegrees(Math.atan2(from.player.posX - step.to.x, step.to.z - from.player.posZ)) + (2.0F * random.nextFloat() - 1.0F) * ASIDE;
        }
        int[] keys = new int[ticks + IN_AIR];
        float[] yaws = new float[keys.length];
        FastPlayer p = from.player.copy();
        StepWorlds worlds = board.worlds(from);
        Movement189 movement = Movement189.on(worlds.at(from.tick));
        int n = 0;
        while (n < keys.length && (n < ticks || !p.onGround)) {
            keys[n] = StepRuns.RUN | (n == jumps && p.onGround ? FastMovement.JUMP : 0);
            yaws[n] = yaw;
            worlds.tick(movement, p, from.tick + n, keys[n], yaw);
            n++;
            if (p.posY < from.player.posY - FELL) {
                return null;
            }
        }
        if (!p.onGround || board.ground.under(p, worlds.at(from.tick + n - 1)) != step.from) {
            return null;
        }
        double away = Math.hypot(step.to.x - p.posX, step.to.z - p.posZ);
        double toward = away < 1.0e-9 ? 0.0 : (p.motionX * (step.to.x - p.posX) + p.motionZ * (step.to.z - p.posZ)) / away;
        if (toward < SLOWEST) {
            return null;
        }
        int[] pressed = Arrays.copyOf(keys, n);
        float[] faced = Arrays.copyOf(yaws, n);
        double chance;
        synchronized (random) {
            chance = random.nextDouble();
        }
        return new Run(new StepArrival(from, step.from, worlds.plays(from, pressed, faced), pressed, faced), FASTER * toward - away + chance);
    }
}
