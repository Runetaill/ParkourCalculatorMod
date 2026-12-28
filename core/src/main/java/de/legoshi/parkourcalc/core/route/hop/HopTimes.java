package de.legoshi.parkourcalc.core.route.hop;

import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.ModelReplay;
import de.legoshi.parkourcalc.core.route.model.MovementRules;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicIntegerArray;
import java.util.function.BiConsumer;
import java.util.function.IntFunction;
import java.util.stream.Collectors;
import java.util.stream.Stream;

public final class HopTimes {

    private static final double ROOM = 0.05;
    private static final int PER_CLICK = 2;
    private static final int APART = 5;
    private static final int SINCE = 4;
    private static final int NEAR_CLICK = 3;

    public static final class Click {
        public final int which;
        public final int first;
        public final int last;
        public final int at;

        public Click(int which, int first, int last, int at) {
            this.which = which;
            this.first = first;
            this.last = last;
            this.at = at;
        }

        private Click(int which, int first, int last) {
            this(which, first, last, (first + last) / 2);
        }
    }

    public interface Near {
        boolean at(int which, double[] box, double y, FastWorld world);

        void turns(int which, FastWorld[] worlds, FastPlayer from, int[] keys, float[] yaws, int click, HopSearch.Keys goesOn);
    }

    public static AtomicIntegerArray late() {
        return new AtomicIntegerArray(HopSearch.MOST + 1);
    }

    interface Lands {
        boolean still(HopNode end, HopNode.Anchor by);
    }

    static final class Press {
        private final int tick;
        private final AtomicIntegerArray late;

        private Press(int tick, AtomicIntegerArray late) {
            this.tick = tick;
            this.late = late;
        }

        int late() {
            return late.get(tick);
        }
    }

    static final class State {
        private final boolean moved;
        private final int first;
        private final int last;
        private final int[] click;

        private State(boolean moved, int first, int last, int[] click) {
            this.moved = moved;
            this.first = first;
            this.last = last;
            this.click = click;
        }
    }

    final FastWorld[] worlds;
    Map<FastWorld, HopScene> scenes;
    FastPlayer origin;
    private final List<List<double[]>> boxes;
    private final int[] lasts;
    private final int[] delays;
    private final Near near;
    private final List<Click> only;
    private final AtomicIntegerArray[] late;
    private final Map<List<Object>, Boolean> vain;
    final State[] start;
    final boolean bySince;
    private boolean far = true;
    private int hatch = -1;
    private boolean opens;

    public HopTimes(List<List<double[]>> boxes, int[] lasts, int[] delays, AtomicIntegerArray[] late, IntFunction<FastWorld> moved, Near near, List<Click> only, List<Click> held, boolean bySince, Map<List<Object>, Boolean> vain) {
        this.vain = vain;
        this.bySince = bySince;
        this.only = only;
        this.start = new State[lasts.length];
        Arrays.setAll(start, i -> lasts[i] == 0 ? new State(false, 0, 0, null) : new State(false, 1, Integer.MAX_VALUE, null));
        held.forEach(click -> start[click.which] = new State(true, click.at, click.at, null));
        this.boxes = boxes;
        this.lasts = lasts;
        this.delays = delays;
        this.late = late;
        this.near = near;
        this.worlds = new FastWorld[1 << lasts.length];
        Arrays.setAll(worlds, moved);
    }

    public HopTimes far(boolean far) {
        this.far = far;
        return this;
    }

    boolean isFar() {
        return far;
    }

    List<Integer> since(State[] states) {
        List<Integer> out = new ArrayList<Integer>();
        for (int i = 0; i < states.length; i++) {
            out.add(lasts[i] > 0 && states[i].moved ? Math.floorDiv(states[i].first, SINCE) : null);
        }
        return out;
    }

    static int moved(State[] states) {
        int out = 0;
        for (int i = 0; i < states.length; i++) {
            out |= states[i].moved ? 1 << i : 0;
        }
        return out;
    }

    private int open(HopNode node) {
        int out = 0;
        for (int i = 0; i < lasts.length; i++) {
            State state = node.times[i];
            out |= state.moved && (lasts[i] == 0 || node.tick < state.first + lasts[i]) ? 1 << i : 0;
        }
        return out;
    }

    boolean covers(State[] some, State[] others) {
        for (int i = 0; i < some.length; i++) {
            if (some[i].moved != others[i].moved || lasts[i] > 0 && (some[i].first > others[i].first || some[i].last < others[i].last)) {
                return false;
            }
        }
        return true;
    }

    void waitsFor(int hatch, boolean opens) {
        this.hatch = hatch;
        this.opens = opens && !start[hatch].moved;
    }

    int ticks(int which) {
        return lasts[which];
    }

    private int early(HopNode node) {
        int before = node.before == null ? 0 : node.before.early;
        boolean seen = node.before != null && allows(hatch, node.tick) && isNear(node, hatch);
        return before > 0 ? before : seen ? node.tick : 0;
    }

    private int least(HopNode node) {
        State state = hatch < 0 ? null : node.times[hatch];
        if (state == null || !state.moved && !(opens && state.click == null)) {
            return 0;
        }
        return (state.moved ? state.first : Math.max(state.first, node.early > 0 ? node.early : node.tick)) + lasts[hatch] + 1;
    }

    void grow(HopNode node, BiConsumer<HopNode, HopScene> out) {
        chooses(node, 0, 0, node.times, 0, out);
    }

    private void chooses(HopNode node, int which, int mask, State[] states, int clicks, BiConsumer<HopNode, HopScene> out) {
        if (which == lasts.length) {
            if ((clicks > 0 || isNarrower(node.times, states)) && !fits(states)) {
                return;
            }
            HopNode as = node.copy(node.shade);
            as.sides = node.sides;
            as.beyond = node.beyond;
            as.score = node.score;
            as.late += clicks * PER_CLICK;
            as.times = states;
            as.early = hatch < 0 ? 0 : early(node);
            as.score = Math.max(node.score, least(as));
            as.press = clicks > 0 ? newest(node.times, states) : null;
            out.accept(as, scenes.get(worlds[mask]));
            return;
        }
        int now = node.tick;
        int ticks = lasts[which];
        int clicked = now - delays[which];
        int bit = 1 << which;
        State state = states[which];
        if (!matters(node, boxes.get(which))) {
            chooses(node, which + 1, state.moved && (ticks == 0 || now < state.first + ticks) ? mask | bit : mask, states, clicks, out);
        } else if (ticks == 0) {
            chooses(node, which + 1, state.moved ? mask | bit : mask, with(states, which, new State(state.moved, now, now, state.click)), clicks, out);
            State click = pressed(node, which, state.first + 1 - delays[which], clicked);
            if (click != null) {
                chooses(node, which + 1, state.moved ? mask : mask | bit, with(states, which, new State(!state.moved, now, now, click.click)), clicks + 1, out);
            }
        } else {
            int first = Math.max(state.first, now - ticks + 1);
            int last = Math.min(state.last, clicked);
            if (state.moved && first <= last) {
                chooses(node, which + 1, mask | bit, with(states, which, new State(true, first, last, new int[]{first, last})), clicks, out);
            }
            if (!state.moved || state.first + ticks <= now) {
                int free = state.moved ? state.first + ticks : state.first;
                State again = pressed(node, which, Math.max(free, now - ticks + 1), clicked);
                if (again != null) {
                    chooses(node, which + 1, mask | bit, with(states, which, again), clicks + 1, out);
                }
                chooses(node, which + 1, mask, with(states, which, new State(false, Math.max(clicked, free), Integer.MAX_VALUE, state.moved && state.click != null ? new int[]{state.click[0], Math.min(state.click[1], now - ticks)} : state.click)), clicks, out);
            }
        }
    }

    private Press newest(State[] old, State[] now) {
        int which = -1;
        for (int i = 0; i < now.length; i++) {
            boolean fresh = now[i].moved && !old[i].moved || lasts[i] == 0 && now[i].moved != old[i].moved || now[i].moved && now[i].first > old[i].last;
            which = fresh && now[i].click != null && (which < 0 || now[i].click[1] > now[which].click[1]) ? i : which;
        }
        return which < 0 ? null : new Press(Math.min(now[which].click[1], HopSearch.MOST), late[which]);
    }

    void blames(HopNode end, int stuck, int by) {
        for (Click click : clicks(end)) {
            if (click.last >= stuck) {
                for (int t = Math.max(0, click.last - NEAR_CLICK); t <= Math.min(HopSearch.MOST, click.last + NEAR_CLICK); t++) {
                    late[click.which].addAndGet(t, by);
                }
                return;
            }
        }
    }

    void forgives() {
        for (AtomicIntegerArray ticks : late) {
            for (int t = 0; t < ticks.length(); t++) {
                ticks.updateAndGet(t, by -> by / 2);
            }
        }
    }

    private static boolean isNarrower(State[] old, State[] now) {
        for (int i = 0; i < now.length; i++) {
            if (now[i].click != null && old[i].click != null && (now[i].click[0] > old[i].click[0] || now[i].click[1] < old[i].click[1])) {
                return true;
            }
        }
        return false;
    }

    private static boolean fits(State[] states) {
        int free = Integer.MIN_VALUE;
        for (int[] click : Arrays.stream(states).map(state -> state.click).filter(Objects::nonNull).sorted(Comparator.comparingInt((int[] click) -> click[1])).toArray(int[][]::new)) {
            free = Math.max(free, click[0]);
            if (free > click[1]) {
                return false;
            }
            free += APART;
        }
        return true;
    }

    private static State[] with(State[] states, int which, State state) {
        State[] out = states.clone();
        out[which] = state;
        return out;
    }

    private boolean allows(int which, int tick) {
        return only.isEmpty() || only.stream().anyMatch(click -> click.which == which && tick >= click.first && tick <= click.last);
    }

    private State pressed(HopNode from, int which, int first, int last) {
        int low = 0;
        int high = 0;
        HopNode sure = null;
        for (HopNode at = from; at != null && at.tick >= Math.max(1, first); at = at.before) {
            if (at.tick <= last && allows(which, at.tick) && isNear(at, which) && !isVain(sure, which, at.tick)) {
                low = at.tick;
                high = Math.max(high, low);
            }
            sure = isLanding(at) ? at : sure;
        }
        return high == 0 ? null : new State(true, low, high, new int[]{low, high});
    }

    private boolean isNear(HopNode node, int which) {
        return near.at(which, node.shade.box(), node.y, node.before.scene.world);
    }

    private static boolean isLanding(HopNode node) {
        return node.ground && node.before != null && !node.before.ground;
    }

    private static List<Object> leg(HopNode land) {
        if (land.leg == null) {
            List<Object> out = new ArrayList<Object>();
            for (HopNode at = land; at != null; at = at.before) {
                if (isLanding(at)) {
                    out.addAll(Arrays.<Object>asList(at.tick, at.place(), (float) at.y));
                }
            }
            land.leg = out;
        }
        return land.leg;
    }

    private boolean isVain(HopNode land, int which, int tick) {
        return land != null && !vain.isEmpty() && vain.getOrDefault(Arrays.<Object>asList(late[which], tick, leg(land)), false);
    }

    private static HopNode landing(HopNode[] line, int tick) {
        for (int t = tick + 1; t < line.length; t++) {
            if (isLanding(line[t])) {
                return line[t];
            }
        }
        return null;
    }

    boolean isVain(HopNode end) {
        if (vain.isEmpty()) {
            return false;
        }
        HopNode[] line = end.line();
        for (Click click : clicks(end)) {
            boolean out = true;
            for (int t = Math.max(1, click.first); t <= click.last && out; t++) {
                out = isVain(landing(line, t), click.which, t);
            }
            if (out) {
                return true;
            }
        }
        return false;
    }

    boolean learns(HopNode end, int stuck, int[] keys, float[] yaws, Lands lands) {
        HopNode[] line = end.line();
        for (Click click : clicks(end)) {
            HopNode land = click.last < stuck ? null : landing(line, click.last);
            if (click.last >= stuck && land != null) {
                int first = Math.max(1, click.first);
                while (first > 1 && !isLanding(line[first])) {
                    first--;
                }
                boolean out = true;
                for (int t = first; t < land.tick; t++) {
                    if (landing(line, t) == land && isNear(line[t], click.which)) {
                        boolean can = turns(land, line, click.which, t, keys, yaws, lands);
                        vain.merge(Arrays.<Object>asList(late[click.which], t, leg(land)), !can, Boolean::logicalAnd);
                        out &= !can || t < click.first || t > click.last;
                    }
                }
                return out;
            }
        }
        return false;
    }

    private boolean turns(HopNode land, HopNode[] line, int which, int click, int[] allKeys, float[] allYaws, Lands lands) {
        FastWorld[] plain = new FastWorld[land.tick];
        int bit = 1 << which;
        int was = lasts[which] == 0 && line[click].times[which].moved ? bit : 0;
        Arrays.setAll(plain, i -> worlds[open(line[i]) & ~bit | was]);
        boolean[] out = {false};
        near.turns(which, plain, origin, Arrays.copyOf(allKeys, land.tick), Arrays.copyOf(allYaws, land.tick), click, (k, y) -> {
            FastPlayer after = ModelReplay.states(plain, 0, origin, k, y)[k.length];
            out[0] = lands.still(land, new HopNode.Anchor(after, k, y));
            return out[0];
        });
        return out[0];
    }

    private static boolean matters(HopNode node, List<double[]> boxes) {
        double[] at = node.shade.box();
        double wide = HopScene.HALF + ROOM + (node.ground ? HopTree.RUN_PUSH + MovementRules.SPRINT_JUMP_PUSH : MovementRules.SPRINT_AIR_PUSH);
        double x = wide + node.shade.fastest(0);
        double z = wide + node.shade.fastest(1);
        double low = node.y + Math.min(node.vy, 0.0) - ROOM;
        double high = node.y + HopScene.TALL + Math.max(node.vy, node.ground ? MovementRules.STEP_HEIGHT : 0.0) + ROOM;
        for (double[] box : boxes) {
            if (at[0] - x < box[3] && at[1] + x > box[0] && at[2] - z < box[5] && at[3] + z > box[2] && low < box[4] && high > box[1]) {
                return true;
            }
        }
        return false;
    }

    List<Integer> plan(HopNode end) {
        return clicks(end).stream().flatMap(click -> Stream.of(click.which, click.first, click.last)).collect(Collectors.toList());
    }

    List<Click> clicks(HopNode end) {
        List<Click> out = new ArrayList<Click>();
        HopNode[] line = end.line();
        for (int i = 0; i < lasts.length; i++) {
            int ticks = lasts[i];
            State held = null;
            State was = start[i];
            for (int t = 0; t < end.tick; t++) {
                State now = line[t].times[i];
                if (ticks == 0 && was.moved != now.moved) {
                    State click = pressed(line[t], i, was.first + 1 - delays[i], t - delays[i]);
                    int[] span = click == null ? now.click : click.click;
                    out.add(new Click(i, span[0], span[1]));
                } else if (ticks > 0) {
                    boolean fresh = now.moved && was.moved && now.first >= was.first + ticks;
                    if (held != null && (fresh || !now.moved)) {
                        out.add(new Click(i, held.first, Math.min(held.last, t - ticks)));
                    }
                    held = now.moved ? now : null;
                }
                was = now;
            }
            if (held != null) {
                out.add(new Click(i, held.first, held.last));
            }
        }
        out.removeIf(click -> click.last < 1);
        out.sort(Comparator.comparingInt((Click click) -> click.first + click.last));
        return Collections.unmodifiableList(out);
    }
}
