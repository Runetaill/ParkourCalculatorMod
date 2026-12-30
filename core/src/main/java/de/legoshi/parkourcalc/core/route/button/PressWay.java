package de.legoshi.parkourcalc.core.route.button;

import de.legoshi.parkourcalc.core.route.hop.HopTimes;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.ButtonHint;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.PistonMove;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.route.model.RoutePresser;
import de.legoshi.parkourcalc.core.route.model.RowsJoined;
import de.legoshi.parkourcalc.core.sim.BlockOverride;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.Predicate;
import java.util.stream.Stream;

final class PressWay {

    static final class Press {
        final PressedBlocks blocks;
        final int click;
        final double pitch;
        final FastWorld seen;

        Press(PressedBlocks blocks, int click, double pitch, FastWorld seen) {
            this.blocks = blocks;
            this.click = click;
            this.pitch = pitch;
            this.seen = seen;
        }

        boolean finds(FastWorld world) {
            return Stream.of(Collections.singletonList(blocks.button), blocks.hatches, blocks.closedLater()).flatMap(List::stream)
                    .allMatch(at -> world.at(at[0], at[1], at[2]).meta == seen.at(at[0], at[1], at[2]).meta) && blocks.pistons.stream().allMatch(piston -> piston.finds(world, seen))
                    && blocks.hints.stream().allMatch(hint -> hint.finds(world, seen));
        }
    }

    private static final int RAMP = 12;

    final FastPlayer player;
    final FastWorld[] worlds;
    final int[] keys;
    final float[] yaws;
    final List<Press> done;
    final boolean clear;
    private final Map<List<Integer>, AtomicIntegerArray> late = new ConcurrentHashMap<List<Integer>, AtomicIntegerArray>();
    final Map<List<Object>, Boolean> vain = new ConcurrentHashMap<List<Object>, Boolean>();

    PressWay(FastPlayer player, FastWorld[] worlds) {
        this(player, worlds, new int[0], new float[0], Collections.<Press>emptyList(), true);
    }

    private PressWay(FastPlayer player, FastWorld[] worlds, int[] keys, float[] yaws, List<Press> done, boolean clear) {
        this.clear = clear;
        this.player = player;
        this.worlds = worlds;
        this.keys = keys;
        this.yaws = yaws;
        this.done = done;
    }

    AtomicIntegerArray late(int[] button) {
        return late.computeIfAbsent(Arrays.asList(button[0], button[1], button[2]), at -> HopTimes.late());
    }

    int presses() {
        return done.size();
    }

    List<Integer> clicks() {
        List<Integer> out = new ArrayList<Integer>();
        for (Press p : done) {
            out.addAll(Arrays.asList(p.click, keys[Math.max(0, p.click - 1)], keys[p.click]));
        }
        return out;
    }

    boolean isSeen() {
        return done.stream().noneMatch(press -> Double.isNaN(press.pitch));
    }

    boolean holds(int[] button) {
        return free(button) > keys.length;
    }

    int free(int[] button) {
        int out = 0;
        for (Press p : done) {
            if (!p.blocks.stays() && Arrays.equals(p.blocks.button, button)) {
                out = Math.max(out, p.click + p.blocks.busy());
            }
        }
        return out;
    }

    int left() {
        return done.stream().filter(p -> !p.blocks.stays()).mapToInt(p -> p.click + p.blocks.busy() - keys.length).filter(ticks -> ticks > 0).min().orElse(0);
    }

    boolean settlesAs(PressWay whole) {
        FastWorld now = settled();
        FastWorld then = whole.settled();
        return timers() == whole.timers() && whole.done.stream().flatMap(press -> press.blocks.moved().stream()).allMatch(at -> now.at(at[0], at[1], at[2]).meta == then.at(at[0], at[1], at[2]).meta);
    }

    private long timers() {
        return done.stream().filter(press -> !press.blocks.stays()).count();
    }

    PressWay needed(PressWay start, Predicate<PressWay> lands) {
        for (Press one : done) {
            for (Press other : done) {
                PressWay out = other != one && !Arrays.equals(other.blocks.button, one.blocks.button) ? null : without(start, one, other);
                if (out != null && out.clear && lands.test(out)) {
                    return out.needed(start, lands);
                }
            }
        }
        return this;
    }

    private PressWay without(PressWay start, Press one, Press other) {
        PressWay out = start;
        for (Press p : done) {
            if (p == one || p == other) {
                continue;
            }
            int from = out.keys.length;
            if (!p.finds(ModelReplay.at(out.worlds, p.click - from))) {
                return null;
            }
            out = out.press(p.blocks, p.click - from, Arrays.copyOfRange(keys, from, p.click + 1), Arrays.copyOfRange(yaws, from, p.click + 1));
            if (Double.isNaN(out.done.get(out.presses() - 1).pitch)) {
                return null;
            }
        }
        return out.walk(Arrays.copyOfRange(keys, out.keys.length, keys.length), Arrays.copyOfRange(yaws, out.keys.length, yaws.length));
    }

    FastWorld settled() {
        return worlds[worlds.length - 1];
    }

    PressWay cut(PressWay start, int row) {
        PressWay out = start;
        for (Press press : done) {
            int from = out.keys.length;
            if (press.click < row) {
                out = out.press(press.blocks, press.click - from, Arrays.copyOfRange(keys, from, press.click + 1), Arrays.copyOfRange(yaws, from, press.click + 1), press.pitch);
            }
        }
        return out.walk(Arrays.copyOfRange(keys, out.keys.length, row), Arrays.copyOfRange(yaws, out.keys.length, row));
    }

    PressWay walk(int[] keys, float[] yaws) {
        return next(worlds, worlds, keys, yaws, done);
    }

    PressWay press(PressedBlocks press, int click, int[] keys, float[] yaws) {
        return press(press, click, keys, yaws, Double.NaN);
    }

    PressWay press(PressedBlocks press, int click, int[] keys, float[] yaws, double known) {
        FastWorld[] now = press.timeline(worlds, click);
        FastPlayer[] states = ModelReplay.states(now, 0, player, keys, yaws);
        List<Press> all = new ArrayList<Press>(done);
        double pitch = PressLook.pitch(worlds, press, states, yaws, click);
        all.add(new Press(press, this.keys.length + click, Double.isNaN(pitch) ? known : pitch, ModelReplay.at(worlds, click)));
        return next(now, press.flicked(later(now, keys.length)), keys, yaws, all);
    }

    private PressWay next(FastWorld[] now, FastWorld[] later, int[] keys, float[] yaws, List<Press> done) {
        FastPlayer[] held = ModelReplay.states(now, 0, player, keys, yaws);
        int[] pressed = ModelReplay.letsGo(now, player, keys, yaws, held[keys.length]);
        FastPlayer[] states = pressed == keys ? held : ModelReplay.states(now, 0, player, pressed, yaws);
        RowsJoined all = RowsJoined.after(this.keys, this.yaws, pressed, yaws);
        return new PressWay(states[keys.length], later == now ? later(now, keys.length) : later, all.keys, all.yaws, done, clear && isClear(now, states, done));
    }

    static boolean isClear(FastWorld[] worlds, FastPlayer[] states, List<Press> done) {
        if (done.stream().allMatch(press -> press.blocks.pistons.isEmpty())) {
            return true;
        }
        for (int t = 0; t + 1 < states.length; t++) {
            if (PistonMove.touches(ModelReplay.at(worlds, t), states[t], states[t + 1])) {
                return false;
            }
        }
        return true;
    }

    PressWay turned(FastPlayer[] states, int[] keys, float[] yaws) {
        List<Press> all = new ArrayList<Press>();
        for (Press p : done) {
            double pitch = ButtonRay.pitch(p.seen, states[p.click], p.blocks.button, p.click == 0 ? states[0].yaw : yaws[p.click - 1], yaws[p.click]);
            if (Double.isNaN(pitch)) {
                return null;
            }
            all.add(new Press(p.blocks, p.click, pitch, p.seen));
        }
        return new PressWay(states[keys.length], worlds, keys, yaws, all, clear);
    }

    FastWorld[] over(FastWorld[] worlds, int firstTick) {
        FastWorld[] out = worlds;
        for (Press p : done) {
            out = p.blocks.timeline(out, p.click - firstTick);
        }
        return out;
    }

    private static FastWorld[] later(FastWorld[] worlds, int from) {
        return Arrays.copyOfRange(worlds, Math.min(from, worlds.length - 1), worlds.length);
    }

    RoutePresser.Pressed pressed(float rest, boolean goesOn) {
        Float[] pitches = new Float[keys.length];
        int[] clicks = new int[done.size()];
        float now = rest;
        int from = -1;
        for (int i = 0; i < clicks.length; i++) {
            Press p = done.get(i);
            int click = clicks[i] = p.click;
            look(pitches, now == rest ? Math.max(from, click - RAMP) : from, now, click, (float) p.pitch);
            boolean soon = i + 1 < clicks.length && done.get(i + 1).click - click <= 2 * RAMP;
            now = soon ? (float) p.pitch : rest;
            from = soon ? click : i + 1 == clicks.length && goesOn ? Math.max(click, Math.min(click + RAMP, keys.length - 1)) : click + RAMP;
            look(pitches, click, (float) p.pitch, from, now);
        }
        return new RoutePresser.Pressed(keys.clone(), yaws.clone(), pitches, clicks, blocks(), new RoutePresser.Blocks() {
            @Override
            public FastWorld[] on(FastWorld[] worlds, int firstTick) {
                return over(worlds, firstTick);
            }

            @Override
            public RoutePresser.Pressed moved(FastPlayer from, FastWorld[] plain, int[] keys, float[] yaws, int[] clicks) {
                PressWay way = clicking(new PressWay(from, plain), keys, yaws, clicks);
                return way == null ? null : way.pressed(rest, goesOn);
            }
        });
    }

    private PressWay clicking(PressWay start, int[] keys, float[] yaws, int[] clicks) {
        int most = Math.min(clicks.length, done.size());
        int first = 0;
        while (first < most && done.get(first).click == clicks[first]) first++;
        int behind = 0;
        while (behind < most - first && this.keys.length - done.get(done.size() - 1 - behind).click == keys.length - clicks[clicks.length - 1 - behind]) behind++;
        return clicking(start, 0, 0, keys, yaws, clicks, first, done.size() - behind);
    }

    private PressWay clicking(PressWay out, int next, int press, int[] keys, float[] yaws, int[] clicks, int first, int behind) {
        if (next == clicks.length) {
            PressWay whole = out.walk(Arrays.copyOfRange(keys, out.keys.length, keys.length), Arrays.copyOfRange(yaws, out.keys.length, yaws.length));
            return whole.clear ? whole : null;
        }
        int spare = done.size() - press - (clicks.length - next);
        for (int skip = 0; skip <= spare; skip++) {
            if (skip > 0 && (press < first || press + skip > behind)) return null;
            PressWay with = clicks(out, done.get(press + skip), clicks[next], keys, yaws);
            PressWay whole = with == null ? null : clicking(with, next + 1, press + skip + 1, keys, yaws, clicks, first, behind);
            if (whole != null) return whole;
        }
        return null;
    }

    private static PressWay clicks(PressWay out, Press p, int click, int[] keys, float[] yaws) {
        int from = out.keys.length;
        if (click < Math.max(from, out.free(p.blocks.button)) || !p.finds(ModelReplay.at(out.worlds, click - from))) return null;
        int[] some = Arrays.copyOfRange(keys, from, click + 1);
        float[] turns = Arrays.copyOfRange(yaws, from, click + 1);
        PressWay with = out.press(p.blocks, click - from, some, turns, out.stillHits(p, click - from, some, turns) ? p.pitch : Double.NaN);
        return with.isSeen() ? with : null;
    }

    private boolean stillHits(Press known, int click, int[] keys, float[] yaws) {
        return ButtonRay.hits(ModelReplay.at(worlds, click), ModelReplay.states(worlds, 0, player, keys, yaws)[click], yaws[click], known.pitch, known.blocks.button);
    }

    private static void look(Float[] pitches, int from, float before, int to, float after) {
        for (int t = from + 1; t <= Math.min(to, pitches.length - 1); t++) {
            float share = (t - from) / (float) (to - from);
            pitches[t] = before + (after - before) * share * share * (3.0F - 2.0F * share);
        }
    }

    List<BlockOverride> blocks() {
        List<BlockOverride> out = new ArrayList<BlockOverride>();
        done.forEach(p -> blocks(p, out));
        return out;
    }

    private static void blocks(Press p, List<BlockOverride> out) {
        PressedBlocks press = p.blocks;
        int first = p.click + 1 + press.delay;
        int last = press.stays() ? BlockOverride.NO_END : p.click + press.ticks;
        for (int[] at : press.hatches) {
            BlockKind k = p.seen.at(at[0], at[1], at[2]);
            out.add(new BlockOverride(first, last, at[0], at[1], at[2], PressedBlocks.spec(k, press.opens()), PressedBlocks.spec(k, !press.opens())).withPlayer(press.byHand()));
        }
        for (int[] at : press.closedLater()) {
            BlockKind k = p.seen.at(at[0], at[1], at[2]);
            out.add(new BlockOverride(last + 1, BlockOverride.NO_END, at[0], at[1], at[2], PressedBlocks.spec(k, false), PressedBlocks.spec(k, true)));
        }
        for (PistonMove piston : press.pistons) {
            out.addAll(piston.rows(p.click, press.ticks));
        }
        for (ButtonHint hint : press.hints) {
            out.add(hint.row(p.click));
        }
        int[] at = press.button;
        BlockKind k = p.seen.at(at[0], at[1], at[2]);
        if (PressedBlocks.isLever(k)) {
            out.add(new BlockOverride(p.click + 1, last, at[0], at[1], at[2], PressedBlocks.leverSpec(k, press.opens()), PressedBlocks.leverSpec(k, !press.opens())).withPlayer(true));
        }
    }
}
