package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.goal.*;
import de.legoshi.parkourcalc.core.route.model.*;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;

final class Front {
    static final int DIRS = Integer.getInteger("f.dirs", 16),
            MOST = Integer.getInteger("f.most", 256),
            COARSE = Integer.getInteger("f.coarse", 1);
    static final double GOALWARD = Double.parseDouble(System.getProperty("f.goalward", "1"));
    static final double[] CARRY = {2.0, 6.0, 11.0},
            UP =
                    {
                        Double.parseDouble(System.getProperty("f.up", "2.5")),
                        Double.parseDouble(System.getProperty("f.up", "2.5")),
                        0.0
                    };
    static final double[] DX = new double[DIRS], DZ = new double[DIRS];

    static {
        for (int i = 0; i < DIRS; i++) {
            DX[i] = Math.cos(2 * Math.PI * i / DIRS);
            DZ[i] = Math.sin(2 * Math.PI * i / DIRS);
        }
    }

    static final double TAU = Double.parseDouble(System.getProperty("f.tau", "3")),
            CHILD = Double.parseDouble(System.getProperty("f.child", "0.5")),
            LEAST = 0.5;
    static final double RAW = Double.parseDouble(System.getProperty("f.raw", "0.6"));
    static final int TOUR = Integer.getInteger("f.tour", 4), HOWS = 32;
    static final int LANES = Integer.getInteger("f.lanes", 1),
            JOBS = Integer.getInteger("f.jobs", 3000);
    static final ConcurrentLinkedQueue<double[]> told = new ConcurrentLinkedQueue<double[]>();

    static final class Near {
        FrontDart.Throw how;
        double miss;

        Near(FrontDart.Throw h, double m) {
            how = h;
            miss = m;
        }
    }

    static final int CLOSE = Integer.getInteger("f.close", 24);
    static final double NEARS = Double.parseDouble(System.getProperty("f.nears", "0.6"));

    static final class Close {
        final Held from;
        final int[] keys;
        final float[] yaws;
        final double miss;

        Close(Held f, int[] k, float[] y, double m) {
            from = f;
            keys = k;
            yaws = y;
            miss = m;
        }
    }

    static final boolean QD = !Boolean.getBoolean("f.noqd");
    static final double CELL = Double.parseDouble(System.getProperty("f.cell", "0.25"));
    static final int SPOTS = Integer.getInteger("f.spots", 128),
            HUNT = Integer.getInteger("f.hunt", 32);

    static final class Pop {
        final Aim aim;
        double least = 9;
        int n;

        Pop(Aim a) {
            aim = a;
        }
    }

    static final class Spot {
        int key;
        Held from;
        int[] keys;
        float[] yaws;
        double miss, speed;
        int tries;
    }

    static final class Aim {
        final StepLand.Node to;
        final Place place;
        final double weight;
        final int[] crossed = new int[4];
        int crossings;
        long thrown;
        double soonest = 1e9;
        final Near[] near = new Near[8];
        volatile Held fin;
        final FrontDart.Throw[] hows = new FrontDart.Throw[HOWS];
        int known;

        Aim(StepLand.Node to, Place p, double w) {
            this.to = to;
            place = p;
            weight = w;
        }

        void nears(Held from, FrontDart.Throw how, double miss) {
            if (miss > 3.0) return;
            int at = how.kind() % near.length;
            if (near[at] == null || miss <= near[at].miss) near[at] = new Near(how, miss);
        }

        final Close[] close = new Close[CLOSE];
        int filled;
        long closed;

        void close(Held from, int[] k, float[] y, int n, double miss, SplittableRandom r) {
            if (!(miss < 6.0) || n < 1) return;
            closed++;
            int at = -1;
            double worst = -1;
            for (int i = 0; i < 3; i++) {
                int j = r.nextInt(CLOSE);
                Close c = close[j];
                double w = c == null ? 1e9 : c.miss;
                if (w > worst) {
                    worst = w;
                    at = j;
                }
            }
            if (miss <= worst)
                close[at] = new Close(from, Arrays.copyOf(k, n), Arrays.copyOf(y, n), miss);
        }

        Close closest(SplittableRandom r) {
            Close out = null;
            for (int i = 0; i < 4; i++) {
                Close c = close[r.nextInt(CLOSE)];
                if (c != null && (out == null || c.miss < out.miss)) out = c;
            }
            return out;
        }

        final Spot[] spotted = new Spot[SPOTS];
        int spots;

        void spots(
                Held from,
                int[] k,
                float[] y,
                int n,
                double miss,
                double x,
                double z,
                double vx,
                double vz,
                SplittableRandom r) {
            if (n < 1) return;
            double[] g = to.region;
            int cx = (int) Math.floor((x - (g[0] + g[1]) / 2) / CELL),
                    cz = (int) Math.floor((z - (g[2] + g[3]) / 2) / CELL);
            int most = (int) (4.0 / CELL);
            if (Math.abs(cx) > most || Math.abs(cz) > most) return;
            int d = (int) Math.floor((Math.atan2(vz, vx) / (2 * Math.PI) + 1) * 8 + 0.5) & 7;
            int key = ((cx + 512) << 14) | ((cz + 512) << 3) | d,
                    at = (key * 0x9E3779B1) >>> 7 & SPOTS - 1;
            double speed = Math.hypot(vx, vz);
            Spot s = spotted[at];
            if (s != null
                    && (s.key == key
                            ? speed <= s.speed + 1e-4
                            : miss >= s.miss && r.nextInt(8) != 0)) return;
            Spot o = new Spot();
            if (s == null) spots++;
            else if (s.key == key) o.tries = s.tries / 2;
            o.key = key;
            o.speed = speed;
            o.miss = miss;
            o.from = from;
            o.keys = Arrays.copyOf(k, n);
            o.yaws = Arrays.copyOf(y, n);
            spotted[at] = o;
        }

        Spot spot(SplittableRandom r) {
            Spot out = null;
            double least = 1e18;
            int want = r.nextInt(3) == 0 ? 1 : 6;
            for (int i = 0; i < 24 && want > 0; i++) {
                Spot s = spotted[r.nextInt(SPOTS)];
                if (s == null) continue;
                want--;
                double c = 2 * s.miss + Math.log(1 + s.tries);
                if (c < least) {
                    least = c;
                    out = s;
                }
            }
            if (out != null) out.tries++;
            return out;
        }

        void crosses(int t) {
            crossed[crossings++ & 3] = t;
            if (crossings < 0) crossings = 4;
        }

        int crossing(SplittableRandom r) {
            int k = Math.min(4, crossings);
            return k == 0 || r.nextInt(4) == 0 ? 0 : crossed[r.nextInt(k)];
        }
    }

    static final double TILE = Double.parseDouble(System.getProperty("f.tile", "0.5"));

    static final class Held {
        final StepArrival at;
        final Held before;
        final Aim by;
        final Place place;
        IdentityHashMap<Aim, Pop> pops;
        final FrontDart.Throw how;
        int slots, tries, listed;
        boolean tells = true;

        Held(StepArrival a, Held b, Aim by, Place p, FrontDart.Throw how) {
            at = a;
            before = b;
            this.by = by;
            place = p;
            this.how = how;
        }

        FastWorld world(Front f, int t) {
            return f.world(at.tick + t);
        }
    }

    static final class Place {
        final StepLand.Node node;
        final double left;
        volatile Aim[] aims;
        final Held[][] rows = new Held[DIRS * CARRY.length][];
        final ArrayList<Held> all = new ArrayList<Held>();
        volatile double togo = Double.NaN;
        boolean begun;
        int slot = -1, first;
        long rounds, landings;

        Place(StepLand.Node n, double l) {
            node = n;
            left = l;
        }

        double x0, y0, z0;

        double togo() {
            return Double.isNaN(togo) ? LEAST * left + 0.0 : togo;
        }

        static double score(FastPlayer p, int row) {
            int d = row / CARRY.length;
            double c = CARRY[row % CARRY.length];
            return DX[d] * (p.posX + c * p.motionX)
                    + DZ[d] * (p.posZ + c * p.motionZ)
                    + UP[row % CARRY.length] * (p.posY + 4.0 * p.motionY);
        }

        final ConcurrentHashMap<Integer, Held> tiles = new ConcurrentHashMap<Integer, Held>();
        static final double PACE = Double.parseDouble(System.getProperty("f.pace", "11")),
                LATE = Double.parseDouble(System.getProperty("f.late", "0.01"));

        static int tile(FastPlayer p, int d) {
            return ((((int) Math.floor(p.posX / TILE)) & 0x1FFF) << 18)
                    | ((((int) Math.floor(p.posZ / TILE)) & 0x1FFF) << 5)
                    | d;
        }

        static double fast(FastPlayer p, int t, int d) {
            return DX[d] * (p.posX + PACE * p.motionX)
                    + DZ[d] * (p.posZ + PACE * p.motionZ)
                    - LATE * t;
        }

        boolean tiled(FastPlayer p, int t, int d) {
            Held h = tiles.get(tile(p, d));
            return h == null || fast(p, t, d) > fast(h.at.player, h.at.tick, d) + 1e-3;
        }

        boolean tiled(FastPlayer p, int t) {
            if (TILE <= 0) return false;
            for (int d = 0; d < DIRS; d++) if (tiled(p, t, d)) return true;
            return false;
        }

        boolean wants(FastPlayer p, int t) {
            if (tiled(p, t)) return true;
            for (int r = 0; r < rows.length; r++) if (wants(p, t, r)) return true;
            return false;
        }

        boolean wants(FastPlayer p, int t, int r) {
            Held[] row = rows[r];
            if (row == null) return true;
            double s = score(p, r);
            for (int k = Math.min(MOST - 1, t / COARSE); k >= 0; k--) {
                Held x = row[k];
                if (x != null) return score(x.at.player, r) < s - 1e-9;
            }
            return true;
        }

        synchronized void takes(Held h) {
            int t = Math.min(MOST - 1, h.at.tick / COARSE);
            FastPlayer p = h.at.player;
            for (int r = 0; r < rows.length; r++) {
                if (!wants(p, h.at.tick, r)) continue;
                if (rows[r] == null) rows[r] = new Held[MOST];
                Held[] row = rows[r];
                double s = score(p, r);
                for (int k = t; k < MOST; k++) {
                    if (row[k] == null) continue;
                    if (score(row[k].at.player, r) > s) break;
                    drops(row[k]);
                    row[k] = null;
                }
                if (row[t] != null) drops(row[t]);
                row[t] = h;
                h.slots++;
                if (h.tells && slot >= 0 && t >= first && t < first + 128)
                    told.add(
                            new double[] {
                                (slot * 48L + r) * 128 + t - first,
                                s - DX[r / 3] * x0 - DZ[r / 3] * z0 - UP[r % 3] * y0
                            });
            }
            if (TILE > 0)
                for (int d = 0; d < DIRS; d++)
                    if (tiled(p, h.at.tick, d)) {
                        h.slots++;
                        Held was = tiles.put(tile(p, d), h);
                        if (was != null) drops(was);
                    }
            if (h.slots > 0) {
                h.listed = all.size();
                all.add(h);
            }
        }

        void drops(Held h) {
            if (--h.slots == 0) {
                Held last = all.remove(all.size() - 1);
                if (last != h) {
                    all.set(h.listed, last);
                    last.listed = h.listed;
                }
            }
        }
    }

    final FastWorld[] worlds;
    final GoalReach goal;
    final StepGround ground;
    final Place[] places;
    final double lowest;
    final Held begins;
    final List<Place> begun = new CopyOnWriteArrayList<Place>(),
            corridor = new CopyOnWriteArrayList<Place>();
    long since = System.nanoTime();
    volatile int best = MOST * COARSE - 6;
    Held end;
    long flights, kept;
    final StringBuilder log = new StringBuilder();
    FrontDart dart;
    final List<FrontDart> all = new ArrayList<FrontDart>();
    int[] endKeys;

    long total() {
        long n = 0;
        for (FrontDart d : all) n += d.ticks;
        return n;
    }

    float[] endYaws;

    Front(FastWorld[] w, FastPlayer start, RouteGoal g, StepLand land, StepMap map) {
        worlds = w;
        wanted = g;
        goal = GoalReach.of(g);
        ground = new StepGround(land, true);
        places = new Place[land.nodes.size()];
        double low = start.posY;
        for (StepLand.Node n : land.nodes) {
            double l = map.left(n);
            if (l < StepMap.NEVER) {
                places[n.id] = new Place(n, l);
                low = Math.min(low, n.height);
            }
        }
        lowest = low;
        for (Place p : places)
            if (p != null) {
                List<Aim> out = new ArrayList<Aim>();
                for (StepMap.Step s : map.known(p.node)) {
                    Place to = places[s.to.id];
                    if (to != null && s.doors.isEmpty())
                        out.add(
                                new Aim(
                                        s.to,
                                        to,
                                        Math.min(1.0, Math.exp((p.left - s.ticks - to.left) / 4.0)) + 0.02));
                }
                p.aims = out.toArray(new Aim[0]);
            }
        StepLand.Node u = ground.under(start, world(0));
        Place first = u == null || places[u.id] == null ? places[land.start.id] : places[u.id];
        begins = new Held(new StepArrival(first.node, start.copy()), null, null, first, null);
        first.takes(begins);
        begun.add(first);
        first.begun = true;
    }

    FastWorld world(int t) {
        return ModelReplay.at(worlds, t);
    }

    int best() {
        return best;
    }

    boolean reaches(FastPlayer p) {
        return goal.reached(p);
    }

    boolean isBelow(FastPlayer p) {
        return p.posY < lowest - FrontDart.PAST;
    }

    static final int EXTRA = Integer.getInteger("f.extra", 0);
    final List<Way> ways = Collections.synchronizedList(new ArrayList<Way>());

    static final class Way {
        final StepArrival at;
        final int[] keys;
        final float[] yaws;

        Way(StepArrival a, int[] k, float[] y) {
            at = a;
            keys = k;
            yaws = y;
        }

        int ticks() {
            return at.tick + keys.length;
        }

        int[] allKeys() {
            int[] o = new int[ticks()];
            System.arraycopy(keys, 0, o, at.tick, keys.length);
            for (StepArrival a = at; a.before != null; a = a.before)
                System.arraycopy(a.keys, 0, o, a.before.tick, a.keys.length);
            return o;
        }

        float[] allYaws() {
            float[] o = new float[ticks()];
            System.arraycopy(yaws, 0, o, at.tick, yaws.length);
            for (StepArrival a = at; a.before != null; a = a.before)
                System.arraycopy(a.yaws, 0, o, a.before.tick, a.yaws.length);
            return o;
        }
    }

    volatile double firstAt;

    synchronized void ends(Held from, Aim aim, FrontDart dart, int[] k, float[] y) {
        int t = from.at.tick + k.length;
        if (EXTRA > 0) {
            if (t < best) {
                ways.add(new Way(from.at, k, y));
                if (t + EXTRA < best) best = t + EXTRA;
            }
            if (end != null && t >= end.at.tick + endKeys.length || t >= best) return;
        }
        if (t >= best) return;
        if (end == null) firstAt = (System.nanoTime() - since) / 1e9;
        best = EXTRA > 0 ? Math.min(best, t + EXTRA) : t;
        aim.place.togo = 0;
        aim.fin =
                new Held(
                        new StepArrival(from.at, aim.to, from.at.player, k, y),
                        from,
                        aim,
                        aim.place,
                        null);
        end = from;
        endKeys = k;
        endYaws = y;
        aim.soonest = Math.min(aim.soonest, k.length);
        if (dart.how() != null) aim.hows[aim.known++ % HOWS] = dart.how();
        log.append(
                String.format(
                        Locale.ROOT,
                        " %d@%.2f",
                        t,
                        Boolean.getBoolean("f.card")
                                ? (System.nanoTime() - since) / 1e9
                                : total() / 1e6));
        for (Held h = from; h != null; h = h.before) {
            Place p = h.place;
            double go = t - h.at.tick;
            if (Double.isNaN(p.togo)) corridor.add(p);
            if (Double.isNaN(p.togo) || go < p.togo) p.togo = go;
        }
    }

    RouteGoal wanted;

    static Aim leads(Place from, StepLand.Node node, Place place) {
        synchronized (from) {
            for (Aim a : from.aims) if (a.to == node) return a;
            Aim by = new Aim(node, place, 0.02);
            Aim[] all = Arrays.copyOf(from.aims, from.aims.length + 1);
            all[all.length - 1] = by;
            from.aims = all;
            return by;
        }
    }

    StepLand.Node lands(Held from, Aim aim, FrontDart dart, FastPlayer p, int ticks) {
        StepLand.Node node = ground.under(p, from.world(this, ticks));
        if (node == null || places[node.id] == null) return dart.chains ? null : node;
        Place place = places[node.id];
        place.landings++;
        if (place.aims.length == 0) return dart.chains && node != aim.to ? null : node;
        int t = from.at.tick + ticks;
        Aim by = aim;
        if (node != aim.to) {
            by = null;
            for (Aim a : from.place.aims) if (a.to == node) by = a;
            if (by == null) by = leads(from.place, node, place);
        }
        by.soonest = Math.min(by.soonest, ticks);
        if (t + LEAST * place.left >= best || !place.wants(p, t)) {
            if (dart.chains)
                dart.made =
                        new Held(
                                new StepArrival(
                                        from.at,
                                        node,
                                        p.copy(),
                                        dart.keys(ticks),
                                        dart.yaws(ticks)),
                                from,
                                by,
                                place,
                                null);
            return node;
        }
        Held next =
                new Held(
                        new StepArrival(
                                from.at, node, p.copy(), dart.keys(ticks), dart.yaws(ticks)),
                        from,
                        by,
                        place,
                        dart.how());
        dart.made = next;
        if (!place.begun)
            synchronized (begun) {
                if (!place.begun) {
                    place.begun = true;
                    begun.add(place);
                }
            }
        if (LANES > 1) dart.later.add(next);
        else place.takes(next);
        kept++;
        if (dart.how() != null) by.hows[by.known++ % HOWS] = dart.how();
        return node;
    }

    String seeds(FastPlayer[] st, int[] keys, float[] yaws) {
        st = ModelReplay.states(worlds, 0, begins.at.player.copy(), keys, yaws);
        Held was = begins;
        int from = 0, lost = 0, n = keys.length, added = 0;
        StepLand.Node v = null;
        List<Held> on = new ArrayList<Held>();
        on.add(begins);
        for (int i = 2; i < n; i++) {
            StepLand.Node u = ground.under(st[i], world(i));
            if (u == null) {
                if (st[i].onGround) lost++;
                v = null;
                continue;
            }
            boolean fresh = u != v || st[i].onGround && !st[i - 1].onGround;
            v = u;
            if (!fresh || i - from < 2) continue;
            if (places[u.id] == null) {
                places[u.id] = new Place(u, n - i);
                places[u.id].aims = new Aim[0];
            }
            Place to = places[u.id];
            Aim by = null;
            for (Aim a : was.place.aims) if (a.to == u) by = a;
            if (by == null) {
                by = new Aim(u, to, 0.1);
                was.place.aims = Arrays.copyOf(was.place.aims, was.place.aims.length + 1);
                was.place.aims[was.place.aims.length - 1] = by;
                added++;
            }
            by.soonest = Math.min(by.soonest, i - from);
            Held h =
                    new Held(
                            new StepArrival(
                                    was.at,
                                    u,
                                    st[i].copy(),
                                    Arrays.copyOfRange(keys, from, i),
                                    Arrays.copyOfRange(yaws, from, i)),
                            was,
                            by,
                            to,
                            null);
            if (!to.begun) begun.add(to);
            to.begun = true;
            to.takes(h);
            on.add(h);
            was = h;
            from = i;
        }
        int[] lk = Arrays.copyOfRange(keys, from, n);
        float[] ly = Arrays.copyOfRange(yaws, from, n);
        if (n < best || end == null) {
            best = n + EXTRA;
            end = was;
            endKeys = lk;
            endYaws = ly;
        }
        if (was.place.aims.length == 0)
            was.place.aims = new Aim[] {new Aim(was.place.node, was.place, 0.1)};
        Aim last = null;
        for (Aim a : was.place.aims) if (a.to.aim) last = a;
        if (last == null)
            for (Place q : places)
                if (q != null && q.node.aim) {
                    last = new Aim(q.node, q, 0.1);
                    was.place.aims = Arrays.copyOf(was.place.aims, was.place.aims.length + 1);
                    was.place.aims[was.place.aims.length - 1] = last;
                    break;
                }
        if (last != null) {
            last.soonest = Math.min(last.soonest, n - from);
            last.place.togo = 0;
            last.fin =
                    new Held(
                            new StepArrival(was.at, last.to, st[n].copy(), lk, ly),
                            was,
                            last,
                            last.place,
                            null);
        }
        for (Held h : on) {
            double go = n - h.at.tick;
            Place q = h.place;
            if (Double.isNaN(q.togo)) corridor.add(q);
            if (Double.isNaN(q.togo) || go < q.togo) q.togo = go;
        }
        return on.size() + " stops, " + lost + " ground ticks off the map, " + added + " new steps";
    }

    double slack(Held h) {
        return h.at.tick + h.place.togo() - best;
    }

    static final class Job {
        Held from;
        Aim by;
        Held base;
        boolean narrow;
    }

    Job job(SplittableRandom r) {
        for (int again = 0; again < 50; again++) {
            Place p = null;
            if (!corridor.isEmpty() && r.nextInt(5) != 0)
                p = corridor.get(r.nextInt(corridor.size()));
            else {
                double least = 1e18;
                for (int i = 0; i < 6; i++) {
                    Place q = begun.get(r.nextInt(begun.size()));
                    double c =
                            GOALWARD * q.left
                                    + 8 * Math.log(1 + q.rounds) / Math.log(2)
                                    + (q.all.isEmpty() ? 1e9 : 0);
                    if (c < least || p == null) {
                        least = c;
                        p = q;
                    }
                }
                p.rounds++;
            }
            Held h = pick(p, r);
            if (h == null) continue;
            h.tries++;
            Job j = new Job();
            if (h.before != null && r.nextDouble() < CHILD) {
                Held from = h.before;
                Held[] row = from.place.rows[r.nextInt(from.place.rows.length)];
                int t =
                        Math.min(MOST - 1, from.at.tick / COARSE)
                                + (r.nextInt(3) == 0 ? r.nextInt(3) - 1 : 0);
                if (row != null && t >= 0 && t < MOST && r.nextInt(3) != 0)
                    for (int k = t; k >= Math.max(0, t - 2); k--) {
                        Held x = row[k];
                        if (x != null) {
                            from = x;
                            break;
                        }
                    }
                j.from = from;
                j.by = h.by;
                j.base = h;
            } else {
                if (p.aims.length == 0) continue;
                Aim a = aim(p, r);
                for (int i = 0; i < 6 && j.base == null; i++) {
                    Held w = any(a.place, r);
                    if (w != null && w.by == a) j.base = w;
                }
                if (j.base == null) j.base = a.fin;
                if (j.base == null) continue;
                j.from = h;
                j.by = a;
            }
            if (j.base.at.keys.length <= 60) return j;
        }
        return null;
    }

    static Held any(Place p, SplittableRandom r) {
        int n = p.all.size();
        if (n == 0) return null;
        try {
            return p.all.get(r.nextInt(n));
        } catch (IndexOutOfBoundsException e) {
            return null;
        }
    }

    Held pick(Place p, SplittableRandom r) {
        Held out = null;
        double least = 1e18;
        for (int i = 0; i < TOUR; i++) {
            Held h = any(p, r);
            if (h == null) continue;
            double c =
                    Math.max(-2, slack(h)) / TAU
                            + 0.7 * Math.log(1 + h.tries)
                            - Math.log(-Math.log(r.nextDouble())) * -0.5;
            if (c < least) {
                least = c;
                out = h;
            }
        }
        return out;
    }

    Aim aim(Place p, SplittableRandom r) {
        Aim[] aims = p.aims;
        double sum = 0;
        double[] up = new double[aims.length];
        for (int i = 0; i < up.length; i++) {
            Aim a = aims[i];
            double w =
                    best < MOST * COARSE - 6
                                    && !Double.isNaN(a.place.togo)
                                    && a.soonest < 1e8
                                    && !Double.isNaN(p.togo)
                            ? 0.02 * a.weight
                                    + Math.exp(
                                            -Math.max(0, a.soonest + a.place.togo - p.togo) / TAU)
                            : a.weight / (Math.sqrt(1 + a.place.landings) * (1 + a.thrown / 200.0));
            sum += w;
            up[i] = sum;
        }
        int at = Arrays.binarySearch(up, r.nextDouble() * sum);
        Aim a = aims[Math.min(at < 0 ? -1 - at : at, up.length - 1)];
        a.thrown++;
        return a;
    }

    Pop pop(Held h, Aim a) {
        synchronized (h) {
            if (h.pops == null) h.pops = new IdentityHashMap<Aim, Pop>();
            Pop q = h.pops.get(a);
            if (q == null) h.pops.put(a, q = new Pop(new Aim(a.to, a.place, 1)));
            return q;
        }
    }

    static final int DRAW = Integer.getInteger("f.draw", 12);

    void hunts(Place p, Aim a, FrontDart dart, SplittableRandom r) {
        Held[] hs = new Held[DRAW];
        Pop[] ps = new Pop[DRAW];
        int n = 0;
        for (int i = 0; i < DRAW; i++) {
            Held h = any(p, r);
            if (h == null) continue;
            Pop q = pop(h, a);
            int k = n++;
            while (k > 0 && ps[k - 1].least > q.least) {
                ps[k] = ps[k - 1];
                hs[k] = hs[k - 1];
                k--;
            }
            ps[k] = q;
            hs[k] = h;
        }
        if (n == 0) return;
        int at = 0;
        double least = 1e18;
        for (int i = 0; i < n; i++) {
            double c = (ps[i].n + 60.0) * (i + 1);
            if (c < least) {
                least = c;
                at = i;
            }
        }
        Pop q = ps[at];
        Held h = hs[at];
        int best = r.nextInt(8) == 0 ? 0 : at;
        for (int i = 0; i < HUNT && a.soonest > 1e8; i++) {
            q.n++;
            flights++;
            Aim from = ps[i % 8 == 7 ? 0 : at].aim;
            Spot sp = r.nextInt(10) < 7 ? from.spot(r) : null;
            Close c = r.nextInt(5) == 0 ? null : from.closest(r);
            dart.near = q.aim;
            if (sp != null) dart.again(h, a, sp.keys, sp.yaws, r.nextBoolean() ? 1.0 : 0.1);
            else if (c != null) dart.again(h, a, c.keys, c.yaws, r.nextBoolean() ? 1.0 : 0.1);
            else dart.flies(h, a, null, 1.0);
            dart.near = null;
            if (dart.last < q.least) q.least = dart.last;
        }
    }

    void runs(int threads, double seconds) {
        long t = System.nanoTime();
        Thread[] ts = new Thread[threads];
        for (int i = 0; i < threads; i++) {
            int k = i;
            ts[i] =
                    new Thread(
                            () ->
                                    run(
                                            k + 1,
                                            () ->
                                                    (seconds > 0
                                                            ? (System.nanoTime() - t) / 1e9
                                                                    > seconds
                                                            : total() > -1e6 * seconds)));
            ts[i].start();
        }
        try {
            for (Thread x : ts) x.join();
        } catch (InterruptedException e) {
        }
    }

    void run(long seed, BooleanSupplier over) {
        SplittableRandom r = new SplittableRandom(seed);
        final FrontDart dart = new FrontDart(this, r);
        synchronized (this) {
            this.dart = dart;
            all.add(dart);
        }
        for (long n = 0; (LANES > 1 ? n % JOBS != 0 : (n & 63) != 0) || !over.getAsBoolean(); n++) {
            if (LANES > 1 && n % JOBS == 0) {
                for (Held x : dart.later) x.place.takes(x);
                dart.later.clear();
            }
            flights += LANES;
            Place p = null;
            boolean on = !corridor.isEmpty() && r.nextInt(5) != 0;
            if (on) p = corridor.get(r.nextInt(corridor.size()));
            else {
                double least = 1e18;
                for (Place q : begun) {
                    double c =
                            GOALWARD * q.left
                                    + 8 * Math.log(1 + q.rounds) / Math.log(2)
                                    + (q.all.isEmpty() ? 1e9 : 0);
                    if (c < least) {
                        least = c;
                        p = q;
                    }
                }
                p.rounds++;
            }
            Held h = pick(p, r);
            if (h == null) continue;
            h.tries++;
            if (h.before != null && r.nextDouble() < CHILD) {
                Held from = h.before;
                Held[] row = from.place.rows[r.nextInt(from.place.rows.length)];
                int t =
                        Math.min(MOST - 1, from.at.tick / COARSE)
                                + (r.nextInt(3) == 0 ? r.nextInt(3) - 1 : 0);
                if (row != null && t >= 0 && t < MOST && r.nextInt(3) != 0)
                    for (int k = t; k >= Math.max(0, t - 2); k--)
                        if (row[k] != null) {
                            from = row[k];
                            break;
                        }
                for (int lane = 0; lane < LANES; lane++)
                    if (h.how == null || r.nextDouble() < RAW)
                        dart.again(from, h.by, h.at.keys, h.at.yaws, r.nextBoolean() ? 1.0 : 0.1);
                    else dart.flies(from, h.by, h.how, r.nextBoolean() ? 1.0 : 0.1);
            } else {
                Aim a = aim(p, r);
                if (HUNT > 0 && a.soonest > 1e8 && r.nextInt(8) != 0) {
                    hunts(p, a, dart, r);
                    continue;
                }
                if (r.nextDouble() < (a.soonest > 1e8 ? NEARS : 0.1)) {
                    Close c = a.closest(r);
                    if (c != null) {
                        Held start = r.nextInt(3) == 0 ? h : c.from;
                        for (int lane = 0; lane < LANES; lane++)
                            dart.again(start, a, c.keys, c.yaws, r.nextBoolean() ? 1.0 : 0.1);
                        continue;
                    }
                }
                FrontDart.Throw base = null;
                int k = r.nextInt(4);
                if (k < 2 && a.known > 0) base = a.hows[r.nextInt(Math.min(HOWS, a.known))];
                else if (k < 3) {
                    Held w = null;
                    for (int i = 0; i < 6 && w == null; i++) {
                        w = any(a.place, r);
                        if (w == null || w.by != a) w = null;
                    }
                    if (w != null && r.nextDouble() < RAW) {
                        for (int lane = 0; lane < LANES; lane++)
                            dart.again(h, a, w.at.keys, w.at.yaws, 1.0);
                        continue;
                    }
                    Near m = a.near[r.nextInt(a.near.length)];
                    base = m == null ? null : m.how;
                }
                for (int lane = 0; lane < LANES; lane++) dart.flies(h, a, base, 1.0);
            }
        }
    }
}
