package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.far.StepClock;
import de.legoshi.parkourcalc.core.route.far.StepPresser;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.stream.Collectors;

public final class PressLeg implements StepPresser {

    private static final int LATER = 24;
    private static final int LONGER = 40;
    private static final int TURNS = 4;
    private static final int GUIDES = 3;
    private static final int WIDE = 60;
    private static final long FIRST_NANOS = 20_000_000L;
    private static final long GUIDE_NANOS = 150_000_000L;
    private static final double LOSS = 0.2;

    private final HopScenes scenes;

    public PressLeg(HopScenes scenes) {
        this.scenes = scenes;
    }

    private static final class Start {
        private final PressWay way;
        private final double rank;
        private HopSearch search;
        private boolean over;

        private Start(PressWay way, double rank) {
            this.way = way;
            this.rank = rank;
        }
    }

    private final class Work {
        private final HopGoal goal;
        private final BooleanSupplier stopped;
        private int most;
        private StepClock until = StepClock.after(0L);
        private PressWay best;

        private Work(HopGoal goal, int most, BooleanSupplier stopped) {
            this.goal = goal;
            this.most = most;
            this.stopped = stopped;
        }

        private boolean over() {
            return stopped.getAsBoolean() || until.over();
        }

        private boolean goes(PressWay from, HopSearch search, long nanos) {
            until = StepClock.after(nanos);
            search.shorterThan(Math.max(1, most - from.keys.length));
            return search.run(this::over);
        }

        private boolean lands(PressWay way) {
            if (way.clear && way.isSeen() && way.keys.length < most) {
                most = way.keys.length;
                best = way;
                return true;
            }
            return false;
        }

        private HopSearch last(PressWay from) {
            return new HopSearch(scenes, true, from.worlds, from.player.copy(), goal, this::over, (keys, yaws, end) -> lands(from.walk(keys, yaws)));
        }

        private void solves(PressWay at, List<List<PressedBlocks>> doors) {
            if (doors.isEmpty()) {
                goes(at, last(at), GUIDE_NANOS);
                return;
            }
            FastWorld[] opened = at.worlds;
            for (List<PressedBlocks> door : doors) {
                opened = now(door.get(0), at).openFrom(opened, 0);
            }
            List<PressWay> guides = new ArrayList<PressWay>();
            HopSearch guide = new HopSearch(scenes, true, opened, at.player.copy(), goal, this::over, (keys, yaws, end) -> guides.add(at.walk(keys, yaws)) && guides.size() >= GUIDES);
            goes(at, guide, GUIDE_NANOS);
            if (guides.isEmpty() && doors.size() == 1) {
                return;
            }
            List<Start> starts = new ArrayList<Start>();
            for (int first = 0; first < doors.size(); first++) {
                List<Start> now = new ArrayList<Start>();
                for (PressedBlocks press : doors.get(first)) {
                    starts(at, press, opened, guides, now);
                }
                for (int next = 1; next < doors.size(); next++) {
                    now = then(at, now, doors.get((first + next) % doors.size()));
                }
                starts.addAll(now);
            }
            starts.sort((a, b) -> Double.compare(a.rank, b.rank));
            for (int turn = 0; turn < TURNS && best == null; turn++) {
                for (Start start : starts) {
                    if (stopped.getAsBoolean() || best != null) {
                        return;
                    }
                    if (!start.over) {
                        start.search = start.search == null ? last(start.way) : start.search;
                        start.over = goes(start.way, start.search, FIRST_NANOS << turn);
                    }
                }
            }
        }

        private List<Start> then(PressWay at, List<Start> before, List<PressedBlocks> door) {
            before.sort((a, b) -> Double.compare(a.rank, b.rank));
            List<Start> out = new ArrayList<Start>();
            for (Start one : before.subList(0, Math.min(WIDE, before.size()))) {
                List<Start> next = new ArrayList<Start>();
                for (PressedBlocks press : door) {
                    starts(one.way, one.way, press, 0, next);
                }
                next.forEach(two -> out.add(new Start(two.way, one.rank + two.rank)));
            }
            return out;
        }

        private void starts(PressWay at, PressedBlocks known, FastWorld[] opened, List<PressWay> guides, List<Start> out) {
            PressedBlocks press = now(known, at);
            starts(at, at, press, 0, out);
            for (PressWay guide : guides) {
                int[] keys = Arrays.copyOfRange(guide.keys, at.keys.length, guide.keys.length);
                float[] yaws = Arrays.copyOfRange(guide.yaws, at.yaws.length, guide.yaws.length);
                for (PressLook.Start start : PressLook.along(at.worlds, opened, press, at.player, keys, yaws, 1, keys.length - 1)) {
                    out.add(new Start(at.press(press, start.click, start.keys, start.yaws), start.loss * LOSS));
                }
                for (int tick = 1; tick < Math.min(LATER, keys.length); tick++) {
                    starts(at, at.walk(Arrays.copyOf(keys, tick), Arrays.copyOf(yaws, tick)), press, tick, out);
                }
            }
        }

        private void starts(PressWay at, PressWay from, PressedBlocks known, int tick, List<Start> out) {
            PressedBlocks press = now(known, from);
            for (PressLook.Start start : PressLook.atOnce(from.worlds, press, from.player)) {
                out.add(new Start(from.press(press, start.click, start.keys, start.yaws), from.keys.length - at.keys.length + start.click + start.loss * LOSS));
            }
        }
    }

    private static PressedBlocks now(PressedBlocks press, PressWay at) {
        List<PressedBlocks> found = press.byHand() ? PressedBlocks.findByHand(at.settled(), press.button, press.button) : Collections.<PressedBlocks>emptyList();
        return found.isEmpty() ? press : found.get(0);
    }

    @Override
    public Leg press(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, HopGoal goal, int most, BooleanSupplier stopped) {
        FastWorld[] plain = new FastWorld[Math.max(most, worlds.length) + LONGER];
        for (int i = 0; i < plain.length; i++) {
            plain[i] = ModelReplay.at(worlds[0], worlds, i);
        }
        Work work = new Work(goal, most, stopped);
        work.solves(new PressWay(from.copy(), plain), doors);
        PressWay way = work.best;
        return way == null ? null : new Leg(way.keys, way.yaws, way.done.stream().map(press -> new Click(press.blocks, press.click)).collect(Collectors.toList()), way.player, way.worlds);
    }

    @Override
    public RoutePresser.Pressed joined(FastPlayer start, FastWorld[] worlds, int[] keys, float[] yaws, List<Click> clicks, float pitch, boolean goesOn) {
        FastWorld[] plain = new FastWorld[keys.length + LONGER];
        for (int i = 0; i < plain.length; i++) {
            plain[i] = ModelReplay.at(worlds[0], worlds, i);
        }
        PressWay way = new PressWay(start.copy(), plain);
        for (Click click : clicks) {
            int from = way.keys.length;
            way = way.press(click.blocks, click.tick - from, Arrays.copyOfRange(keys, from, click.tick + 1), Arrays.copyOfRange(yaws, from, click.tick + 1));
        }
        way = way.walk(Arrays.copyOfRange(keys, way.keys.length, keys.length), Arrays.copyOfRange(yaws, way.keys.length, yaws.length));
        return way.pressed(pitch, goesOn);
    }
}
