package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.far.StepClock;
import de.legoshi.parkourcalc.core.route.far.StepPresser;
import de.legoshi.parkourcalc.core.route.far.StepWorlds;
import de.legoshi.parkourcalc.core.route.hop.HopGoal;
import de.legoshi.parkourcalc.core.route.hop.HopScenes;
import de.legoshi.parkourcalc.core.route.hop.HopSearch;
import de.legoshi.parkourcalc.core.route.model.FacingTurn;
import de.legoshi.parkourcalc.core.route.model.FastMovement;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.HeapFloor;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.MovementRules;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RouteWhy;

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
    private static final int LONG_TURNS = 12;
    private static final int LONGEST_TURN = 5;
    private static final int LONG_PATIENCE = 16;
    private static final int GUIDES = 3;
    private static final int WIDE = 60;
    private static final long FIRST_NANOS = 20_000_000L;
    private static final long GUIDE_NANOS = 150_000_000L;
    private static final long MOST_GROWN = 10_000L;
    private static final double LOSS = 0.2;
    private static final int SHIFTS = 2;
    private static final int STAYS = 6;
    private static final int[] STRAIGHT = {FastMovement.W | FastMovement.SPRINT, FastMovement.W, FastMovement.W | FastMovement.SPRINT | FastMovement.JUMP, FastMovement.W | FastMovement.JUMP, 0};

    private final HopScenes scenes;

    public PressLeg(HopScenes scenes) {
        this.scenes = scenes;
    }

    private static final class Start {
        private final PressWay way;
        private final double rank;
        private final PressWay guide;
        private HopSearch search;
        private boolean over;

        private Start(PressWay way, double rank, PressWay guide) {
            this.way = way;
            this.guide = guide;
            this.rank = rank;
        }
    }

    private final class Work {
        private final HopGoal goal;
        private final BooleanSupplier stopped;
        private final long patience;
        private int most;
        private StepClock until = StepClock.after(0L);
        private PressWay best;
        private PressWay slips;
        private boolean flies;

        private Work(HopGoal goal, int most, long patience, BooleanSupplier stopped) {
            this.goal = goal;
            this.most = most;
            this.patience = patience;
            this.stopped = stopped;
        }

        private boolean over() {
            return stopped.getAsBoolean() || until.over();
        }

        private boolean goes(PressWay from, HopSearch search, long nanos) {
            until = StepClock.after(nanos);
            search.shorterThan(Math.max(1, most - from.keys.length));
            return search.run(() -> over() || isLarge(search)) || isLarge(search);
        }

        private boolean isLarge(HopSearch search) {
            return search.grown > HeapFloor.room(MOST_GROWN);
        }

        private boolean lands(PressWay way) {
            if (way.clear && way.isSeen() && way.keys.length < most) {
                if (goal.hangs() && !StepWorlds.holds(way.worlds, way.player)) {
                    slips = slips == null ? way : slips;
                    return false;
                }
                most = way.keys.length;
                best = way;
                return true;
            }
            return false;
        }

        private HopSearch last(PressWay from) {
            return new HopSearch(scenes, true, from.worlds, from.player.copy(), goal, this::over, (keys, yaws, end) -> lands(from.walk(keys, yaws)));
        }

        private void solves(PressWay at, List<List<PressedBlocks>> doors, Guide known) {
            if (doors.isEmpty()) {
                goes(at, last(at), patience);
                return;
            }
            FastWorld[] opened = PressLeg.opened(at, doors);
            List<PressWay> guides = new ArrayList<PressWay>();
            if (known != null) {
                guides.add(at.walk(known.keys, known.yaws));
            }
            HopSearch through = guide(at, opened, guides);
            FastWorld[] gone = gone(at, doors);
            HopSearch around = gone == null ? null : guide(at, gone, guides);
            boolean over = false;
            boolean past = gone == null;
            for (long spent = 0L; spent < patience && guides.isEmpty() && !(over && past); spent += FIRST_NANOS) {
                over = over || goes(at, through, FIRST_NANOS);
                if (guides.isEmpty() && !past) {
                    past = goes(at, around, FIRST_NANOS);
                    opened = guides.isEmpty() ? opened : gone;
                }
            }
            flies = !guides.isEmpty();
            if (guides.isEmpty()) {
                RouteWhy.notes(over && past ? "no way through even with the door open" : "ran out of time before a way through the open door");
            }
            if (guides.isEmpty() && doors.size() == 1 && !movesAround(at.player, doors.get(0))) {
                return;
            }
            List<Start> starts = new ArrayList<Start>();
            for (int first = 0; first < doors.size(); first++) {
                List<Start> now = new ArrayList<Start>();
                for (PressedBlocks press : doors.get(first)) {
                    starts(at, press, opened, guides, now);
                }
                for (int next = 1; next < doors.size() && best == null; next++) {
                    now = then(at, now, doors.get((first + next) % doors.size()), next == doors.size() - 1);
                }
                for (int i = 0; i < now.size() && doors.size() == 1 && best == null; i++) {
                    follows(now.get(i));
                }
                if (best != null || stopped.getAsBoolean()) {
                    return;
                }
                starts.addAll(now);
            }
            if (!guides.isEmpty()) {
                RouteWhy.notes(starts.isEmpty() ? "the button is never in reach and sight on the way" : "clicked, but the way after the click does not land");
            }
            if (!guides.isEmpty() && doors.size() == 1) {
                stays(at, doors.get(0), opened, starts);
                if (best != null || stopped.getAsBoolean()) {
                    return;
                }
            }
            starts.sort((a, b) -> Double.compare(a.rank, b.rank));
            int turns = patience >= LONG_PATIENCE * GUIDE_NANOS ? LONG_TURNS : TURNS;
            for (int turn = 0; turn < turns && best == null; turn++) {
                for (Start start : starts) {
                    if (stopped.getAsBoolean() || best != null) {
                        return;
                    }
                    if (!start.over) {
                        start.search = start.search == null ? last(start.way) : start.search;
                        start.over = goes(start.way, start.search, FIRST_NANOS << Math.min(turn, LONGEST_TURN));
                    }
                }
            }
        }

        private void stays(PressWay at, List<PressedBlocks> door, FastWorld[] opened, List<Start> starts) {
            List<Stay> stays = new ArrayList<Stay>();
            for (int tick = STAYS; tick < LATER; tick += STAYS) {
                stays.add(new Stay(at, opened, tick));
            }
            for (long spent = 0L; spent < patience && !stays.isEmpty() && best == null && !stopped.getAsBoolean(); spent += FIRST_NANOS) {
                stays.removeIf(stay -> best == null && stay.ends(door, starts));
            }
        }

        private final class Stay {
            private final PressWay at;
            private final FastWorld[] worlds;
            private final List<PressWay> guides = new ArrayList<PressWay>();
            private final HopSearch search;

            private Stay(PressWay at, FastWorld[] opened, int tick) {
                this.at = at;
                worlds = opened.clone();
                System.arraycopy(at.worlds, 0, worlds, 0, Math.min(tick, worlds.length));
                search = guide(at, worlds, guides);
            }

            private boolean ends(List<PressedBlocks> door, List<Start> starts) {
                boolean over = goes(at, search, FIRST_NANOS);
                if (guides.isEmpty()) {
                    return over;
                }
                List<Start> now = new ArrayList<Start>();
                for (PressedBlocks press : door) {
                    starts(at, press, worlds, guides, now);
                }
                for (int i = 0; i < now.size() && best == null && !stopped.getAsBoolean(); i++) {
                    follows(now.get(i));
                }
                starts.addAll(now);
                return true;
            }
        }

        private HopSearch guide(PressWay at, FastWorld[] opened, List<PressWay> guides) {
            return new HopSearch(scenes, true, opened, at.player.copy(), goal, this::over, (keys, yaws, end) -> guides.add(at.walk(keys, yaws)) && guides.size() >= GUIDES);
        }

        private void follows(Start start) {
            PressWay way = start.way;
            int played = way.keys.length;
            for (int shift = -SHIFTS; start.guide != null && shift <= SHIFTS && best == null; shift++) {
                int from = Math.max(0, Math.min(start.guide.keys.length, played + shift));
                ends(way, Arrays.copyOfRange(start.guide.keys, from, start.guide.keys.length), Arrays.copyOfRange(start.guide.yaws, from, start.guide.keys.length));
            }
            double[] to = goal.middle();
            float yaw = (float) Math.toDegrees(Math.atan2(way.player.posX - to[0], to[1] - way.player.posZ));
            for (int i = 0; i < STRAIGHT.length && best == null; i++) {
                int[] keys = new int[LATER];
                float[] yaws = new float[LATER];
                Arrays.fill(keys, STRAIGHT[i]);
                Arrays.fill(yaws, FacingTurn.follow(way.player.yaw, yaw));
                ends(way, keys, yaws);
            }
        }

        private void ends(PressWay way, int[] keys, float[] yaws) {
            FastPlayer[] states = ModelReplay.states(way.worlds, 0, way.player, keys, yaws);
            for (int t = 1; t < states.length; t++) {
                if (goal.reached(states[t], ModelReplay.at(way.worlds, t)) && (lands(way.walk(Arrays.copyOf(keys, t), Arrays.copyOf(yaws, t))) || !goal.hangs())) {
                    return;
                }
            }
        }

        private List<Start> then(PressWay at, List<Start> before, List<PressedBlocks> door, boolean last) {
            before.sort((a, b) -> Double.compare(a.rank, b.rank));
            List<Start> out = new ArrayList<Start>();
            for (Start one : before.subList(0, Math.min(WIDE, before.size()))) {
                List<Start> next = new ArrayList<Start>();
                for (PressedBlocks press : door) {
                    starts(one.way, one.way, press, one.guide, next);
                }
                next.forEach(two -> out.add(new Start(two.way, one.rank + two.rank, one.guide)));
                for (int i = 0; i < next.size() && last && best == null; i++) {
                    follows(next.get(i));
                }
                if (best != null || stopped.getAsBoolean()) {
                    return out;
                }
            }
            return out;
        }

        private void starts(PressWay at, PressedBlocks known, FastWorld[] opened, List<PressWay> guides, List<Start> out) {
            PressedBlocks press = now(known, at);
            starts(at, at, press, null, out);
            for (PressWay guide : guides) {
                int[] keys = Arrays.copyOfRange(guide.keys, at.keys.length, guide.keys.length);
                float[] yaws = Arrays.copyOfRange(guide.yaws, at.yaws.length, guide.yaws.length);
                for (PressLook.Start start : PressLook.along(at.worlds, opened, press, at.player, keys, yaws, 1, keys.length - 1)) {
                    out.add(new Start(at.press(press, start.click, start.keys, start.yaws), start.loss * LOSS, guide));
                }
                for (int tick = 1; tick < Math.min(LATER, keys.length); tick++) {
                    starts(at, at.walk(Arrays.copyOf(keys, tick), Arrays.copyOf(yaws, tick)), press, guide, out);
                }
            }
        }

        private void starts(PressWay at, PressWay from, PressedBlocks known, PressWay guide, List<Start> out) {
            PressedBlocks press = now(known, from);
            for (PressLook.Start start : PressLook.atOnce(from.worlds, press, from.player)) {
                out.add(new Start(from.press(press, start.click, start.keys, start.yaws), from.keys.length - at.keys.length + start.click + start.loss * LOSS, guide));
            }
        }
    }

    private static boolean movesAround(FastPlayer p, List<PressedBlocks> door) {
        return door.stream().flatMap(press -> press.moved().stream()).anyMatch(at -> p.posX + MovementRules.HALF_WIDTH > at[0] && p.posX - MovementRules.HALF_WIDTH < at[0] + 1.0
                && p.posZ + MovementRules.HALF_WIDTH > at[2] && p.posZ - MovementRules.HALF_WIDTH < at[2] + 1.0 && p.posY + MovementRules.HEIGHT > at[1] && p.posY < at[1] + 1.0);
    }

    private static PressedBlocks now(PressedBlocks press, PressWay at) {
        List<PressedBlocks> found = press.byHand() ? PressedBlocks.findByHand(at.settled(), press.button, press.button) : Collections.<PressedBlocks>emptyList();
        return found.isEmpty() ? press : found.get(0);
    }

    private static FastWorld[] opened(PressWay at, List<List<PressedBlocks>> doors) {
        FastWorld[] out = at.worlds;
        for (List<PressedBlocks> door : doors) {
            out = now(door.get(0), at).openFrom(out, 0);
        }
        return out;
    }

    private static FastWorld[] gone(PressWay at, List<List<PressedBlocks>> doors) {
        return doors.size() == 1 && doors.get(0).get(0).byHand() ? now(doors.get(0).get(0), at).goneFrom(at.worlds) : null;
    }

    private static PressWay start(FastPlayer from, FastWorld[] worlds, int most) {
        FastWorld[] plain = new FastWorld[Math.max(most, worlds.length) + LONGER];
        for (int i = 0; i < plain.length; i++) {
            plain[i] = ModelReplay.at(worlds[0], worlds, i);
        }
        return new PressWay(from.copy(), plain);
    }

    @Override
    public FastWorld[] opened(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most) {
        return opened(start(from, worlds, most), doors);
    }

    @Override
    public FastWorld[] around(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, int most) {
        PressWay at = start(from, worlds, most);
        FastWorld[] gone = gone(at, doors);
        return gone == null ? opened(at, doors) : gone;
    }

    @Override
    public Leg press(FastPlayer from, FastWorld[] worlds, List<List<PressedBlocks>> doors, HopGoal goal, int most, Guide guide, int patience, BooleanSupplier stopped) {
        Work work = new Work(goal, most, patience * GUIDE_NANOS, stopped);
        work.solves(start(from, worlds, most), doors, guide);
        PressWay way = work.best == null ? work.slips : work.best;
        return way == null ? work.flies ? Leg.ONLY_THROUGH : null : new Leg(way.keys, way.yaws, way.done.stream().map(press -> new Click(press.blocks, press.click)).collect(Collectors.toList()), way.player, way.worlds);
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
