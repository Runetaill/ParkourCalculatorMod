package de.legoshi.parkourcalc.core.route.far;

import de.legoshi.parkourcalc.core.route.hop.HopLine;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import de.legoshi.parkourcalc.core.route.wild.WildArrival;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

final class StepArrival implements KeptLines.Owner {

    private static final double SAME_PLACE = 0.02;
    private static final double SAME_HEIGHT = 0.01;
    private static final double SAME_SPEED = 0.02;
    private static final double APART = 1.5;
    private static final double ALIKE = 0.3;
    private static final double ALIKE_SPEED = 0.08;

    static final class Missed {
        final StepMap.Step step;
        final boolean reaches;
        final double left;

        Missed(StepMap.Step step, boolean reaches, double left) {
            this.step = step;
            this.reaches = reaches;
            this.left = left;
        }
    }

    static final class Notes {
        final Map<Integer, Integer> levels = new HashMap<Integer, Integer>();
        final Map<Integer, Integer> possible = new ConcurrentHashMap<Integer, Integer>();
        final Map<Integer, Integer> expected = new ConcurrentHashMap<Integer, Integer>();
        final Map<Integer, Integer> caught = new HashMap<Integer, Integer>();
        final Set<Integer> busy = new HashSet<Integer>();
        final Map<Integer, Integer> liked = new ConcurrentHashMap<Integer, Integer>();
        final Set<Integer> vain = ConcurrentHashMap.newKeySet();
        final Map<Integer, Integer> glided = new ConcurrentHashMap<Integer, Integer>();
        final Map<Integer, Integer> soaked = new ConcurrentHashMap<Integer, Integer>();
        final Set<List<Integer>> vainBefore = ConcurrentHashMap.newKeySet();
        final Map<Integer, Boolean> direct = new ConcurrentHashMap<Integer, Boolean>();
        final Set<Long> dead = ConcurrentHashMap.newKeySet();
        final Set<Integer> given = ConcurrentHashMap.newKeySet();
        final Map<StepLand.Node, Missed> missed = new ConcurrentHashMap<StepLand.Node, Missed>();
        final Map<Integer, Integer> aimed = new HashMap<Integer, Integer>();
        final Set<StepMap.Step> wanted = new HashSet<StepMap.Step>();
    }

    final StepArrival before;
    final StepLand.Node node;
    final FastPlayer player;
    final int tick;
    final boolean guessed;
    final int[] keys;
    final float[] yaws;
    private volatile Notes notes;
    double crowd;
    int tried;
    int drifts;
    double sure;
    boolean drifting;
    boolean further;
    boolean slips;
    boolean runsUp;
    volatile boolean moved;
    volatile boolean laid;
    volatile HopLine line;
    volatile StepDarts.Held held;
    Double webs;
    int glides;
    Boolean wet;
    List<StepLand.Node> around;
    List<StepArrival> pieces;
    WildArrival wild;
    StepArrival askedFrom;
    StepMap.Step asked;
    boolean goesOn;
    StepWorlds worlds;
    List<StepPresser.Click> clicks = Collections.emptyList();
    Set<StepMap.Step> toward;

    @Override
    public void rests() {
        line = null;
    }

    StepArrival(StepLand.Node node, FastPlayer player) {
        this(null, node, player, new int[0], new float[0]);
    }

    StepArrival(StepArrival before, StepLand.Node node, FastPlayer player, int[] keys, float[] yaws) {
        this.before = before;
        this.node = node;
        this.player = player;
        this.keys = keys;
        this.yaws = yaws;
        this.tick = before == null ? 0 : before.tick + keys.length;
        this.worlds = before == null ? null : before.worlds;
        this.guessed = before != null && before.guessed;
    }

    private StepArrival(StepLand.Node node, FastPlayer player, int tick) {
        this.before = null;
        this.node = node;
        this.player = player;
        this.keys = new int[0];
        this.yaws = new float[0];
        this.tick = tick;
        this.guessed = true;
    }

    static StepArrival guess(StepLand.Node node, FastPlayer player, int tick) {
        return new StepArrival(node, player, tick);
    }

    Notes notes() {
        Notes known = notes;
        if (known == null) {
            synchronized (this) {
                known = notes;
                if (known == null) {
                    known = new Notes();
                    notes = known;
                }
            }
        }
        return known;
    }

    void asks(StepArrival via, StepMap.Step step) {
        askedFrom = via;
        asked = step;
    }

    StepMap.Step missed(StepLand.Node node) {
        Notes known = notes;
        Missed miss = known == null ? null : known.missed.get(node);
        return miss == null ? null : miss.step;
    }

    int[] allKeys() {
        int[] out = new int[tick];
        for (StepArrival at = this; at != null; at = at.before) {
            System.arraycopy(at.keys, 0, out, at.tick - at.keys.length, at.keys.length);
        }
        return out;
    }

    float[] allYaws() {
        float[] out = new float[tick];
        for (StepArrival at = this; at != null; at = at.before) {
            System.arraycopy(at.yaws, 0, out, at.tick - at.yaws.length, at.yaws.length);
        }
        return out;
    }

    void ends(StepMap.Step step, StepMap.Step onward) {
        if (step != null) {
            notes().dead.add(both(step, onward));
        }
    }

    boolean gives(StepArrival landing) {
        return notes().given.add(Objects.hash(landing.player.posX, landing.player.posZ, landing.player.motionX, landing.player.motionY, landing.player.motionZ));
    }

    boolean isDead() {
        Notes known = notes;
        return known != null && !known.dead.isEmpty();
    }

    boolean fails(StepMap.Step step, StepMap.Step onward) {
        Notes known = notes;
        return known != null && (known.vain.contains(step.to.id) || onward != null && known.dead.contains(both(step, onward)));
    }

    private static long both(StepMap.Step step, StepMap.Step onward) {
        return (long) step.to.id << 32 | onward.to.id;
    }

    boolean springs() {
        return springs(player);
    }

    static boolean springs(FastPlayer player) {
        return player.onGround && player.motionY > Movement189.jumpMotion(player.jumpBoost);
    }

    boolean same(FastPlayer other) {
        return player.onGround == other.onGround && Math.hypot(player.posX - other.posX, player.posZ - other.posZ) < SAME_PLACE && Math.abs(player.posY - other.posY) < SAME_HEIGHT;
    }

    boolean exact(FastPlayer other) {
        return player.posX == other.posX && player.posY == other.posY && player.posZ == other.posZ
                && player.motionX == other.motionX && player.motionY == other.motionY && player.motionZ == other.motionZ;
    }

    boolean near(FastPlayer other) {
        return Math.hypot(player.posX - other.posX, player.posZ - other.posZ) < APART;
    }

    boolean alike(FastPlayer other) {
        return Math.hypot(player.posX - other.posX, player.posZ - other.posZ) < ALIKE && Math.hypot(player.motionX - other.motionX, player.motionZ - other.motionZ) < ALIKE_SPEED;
    }

    boolean leadsTo(StepMap.Step step) {
        return (toward == null || toward.stream().anyMatch(onward -> onward.to == step.to)) && (!node.swims() || swims() || StepFlight.reaches(player, step.to));
    }

    private boolean swims() {
        double[] around = StepBlocks.around((int) Math.floor(node.x), (int) Math.floor(node.z));
        double x = player.posX + player.motionX;
        double z = player.posZ + player.motionZ;
        return x > around[0] && x < around[1] && z > around[2] && z < around[3];
    }

    boolean covers(StepArrival later) {
        FastPlayer a = player;
        FastPlayer b = later.player;
        return tick <= later.tick && (toward == null || later.toward != null && toward.containsAll(later.toward)) && Math.abs(a.posX - b.posX) + Math.abs(a.posZ - b.posZ) < SAME_PLACE && Math.abs(a.posY - b.posY) < SAME_HEIGHT
                && Math.abs(a.motionX - b.motionX) + Math.abs(a.motionZ - b.motionZ) < SAME_SPEED && Math.abs(a.motionY - b.motionY) < SAME_SPEED;
    }
}
