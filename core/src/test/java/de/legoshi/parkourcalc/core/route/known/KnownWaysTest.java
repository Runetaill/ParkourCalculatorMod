package de.legoshi.parkourcalc.core.route.known;

import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.Movement189;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Collections;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertNotSame;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

public class KnownWaysTest {

    private static final BlockKind STONE = BlockKind.of("minecraft:stone", 0, 0.6F, new double[]{0, 0, 0, 1, 1, 1});
    private static final float[] PLACE = {0.0F, 0.5F, 1.0F, 0.5F, 0.0F};
    private static final double[] FROM = {0.5, 1.0, 0.5};
    private static final double[] TO = {4.5, 1.0, 0.5};

    @Rule
    public final TemporaryFolder folder = new TemporaryFolder();

    private final FastWorld world = new FastWorld(-40, -10, -40, 40, 20, 40);
    private Path file;

    @Before
    public void builds() {
        world.set(0, 0, 0, STONE);
        world.set(4, 0, 0, STONE);
        file = KnownWays.file(folder.getRoot().toPath(), "a world");
    }

    private FastPlayer start() {
        FastPlayer player = new FastPlayer();
        Movement189.on(world).reset(player, 0.5, 1.0, 0.5, 0.0, -0.0784000015258789, 0.0, -90.0F);
        player.onGround = true;
        return player;
    }

    private static FastPlayer end(FastPlayer from, double x) {
        FastPlayer end = from.copy();
        end.posX = x;
        return end;
    }

    private KnownWays again() {
        KnownFile.forgets();
        return KnownWays.open(file, world, start());
    }

    @Test
    public void waysComeBackAsTheyWereWritten() throws IOException {
        KnownWays ways = KnownWays.open(file, world, start());
        KnownLeg root = ways.root(start(), PLACE);
        KnownLeg first = ways.after(root, new int[]{1, 2, 3}, new float[]{10.5F, 11.25F, -370.0F}, Collections.<KnownClick>emptyList(), end(start(), 2.5), new float[]{0.0F, 2.5F, 1.0F, 0.5F, 0.0F});
        ways.after(first, new int[]{4}, new float[]{0.125F}, Collections.<KnownClick>emptyList(), end(start(), 4.5), new float[]{0.0F, 4.5F, 1.0F, 0.5F, 1.0F});
        ways.write();
        List<KnownLeg> all = again().all();
        assertEquals(3, all.size());
        assertTrue(all.get(0).isRoot());
        assertEquals(start().describe(), all.get(0).start().describe());
        assertArrayEquals(new int[]{1, 2, 3}, all.get(1).keys);
        assertArrayEquals(new float[]{10.5F, 11.25F, -370.0F}, all.get(1).yaws, 0.0F);
        assertEquals(all.get(1), all.get(2).before);
        assertTrue(all.get(2).ends(end(start(), 4.5)));
        assertFalse(all.get(2).ends(end(start(), 4.6)));
    }

    @Test
    public void startsThatDifferOnlyInHitboxOrFullTurnsStayApart() throws IOException {
        FastPlayer pressed = start();
        pressed.minZ = Math.nextUp(pressed.minZ);
        FastPlayer turned = start();
        turned.follows = true;
        turned.facing = turned.yaw - 720.0F;
        FastPlayer home = start();
        home.follows = true;
        home.facing = home.yaw;
        KnownWays ways = KnownWays.open(file, world, start());
        KnownLeg root = ways.root(start(), PLACE);
        assertNotSame(root, ways.root(pressed, PLACE));
        assertNotSame(ways.root(home, PLACE), ways.root(turned, PLACE));
        assertSame(root, ways.root(start(), PLACE));
        ways.write();
        List<KnownLeg> all = again().all();
        assertEquals(4, all.size());
        assertEquals(pressed.minZ, all.get(1).start().minZ, 0.0);
        assertEquals(turned.facing, all.get(3).start().facing, 0.0F);
    }

    @Test
    public void anotherSpeedKnowsNothingOfTheseWays() throws IOException {
        KnownWays ways = KnownWays.open(file, world, start());
        ways.root(start(), PLACE);
        ways.write();
        FastPlayer quick = start();
        quick.speed = 2;
        KnownFile.forgets();
        assertTrue(KnownWays.open(file, world, quick).all().isEmpty());
        assertEquals(1, KnownWays.open(file, world, start()).all().size());
    }

    @Test
    public void aJumpThatCannotLandHoldsOnlyWhileItsBlocksStay() throws IOException {
        KnownWays ways = KnownWays.open(file, world, start());
        ways.says(world, FROM, TO, 0, true, 3.0);
        ways.write();
        KnownWays again = again();
        KnownHop hop = again.hop(world, FROM, TO, 0);
        assertNotNull(hop);
        assertTrue(hop.never);
        assertNull(again.hop(world, TO, FROM, 0));
        world.set(20, 5, 20, STONE);
        assertNotNull(again.hop(world, FROM, TO, 0));
        world.set(2, 0, 0, STONE);
        assertNull(again.hop(world, FROM, TO, 0));
    }

    @Test
    public void aVeryLongRouteStaysReadable() throws IOException {
        KnownWays ways = KnownWays.open(file, world, start());
        ways.whole(start(), new int[25_000], new float[25_000], Collections.<KnownClick>emptyList(), end(start(), 4.5));
        ways.write();
        assertEquals(25_000, again().wholes(start()).get(0).keys.length);
    }

    @Test
    public void manyLongRoutesDropTheOldestOnes() throws IOException {
        for (int i = 0; i < 6; i++) {
            KnownWays ways = again();
            ways.whole(start(), new int[450_000 - i], new float[450_000 - i], Collections.<KnownClick>emptyList(), end(start(), 4.5 + 4.0 * i));
            ways.write();
        }
        assertEquals(4, again().wholes(start()).size());
    }

    @Test
    public void onlyTheShortestWholeRouteToAPlaceIsKept() {
        KnownWays ways = KnownWays.open(file, world, start());
        ways.whole(start(), new int[30], new float[30], Collections.<KnownClick>emptyList(), end(start(), 4.5));
        ways.whole(start(), new int[20], new float[20], Collections.<KnownClick>emptyList(), end(start(), 4.7));
        ways.whole(start(), new int[25], new float[25], Collections.<KnownClick>emptyList(), end(start(), 4.4));
        ways.whole(start(), new int[40], new float[40], Collections.<KnownClick>emptyList(), end(start(), 8.5));
        List<KnownLeg> all = ways.wholes(start());
        assertEquals(2, all.size());
        assertEquals(20, all.get(0).keys.length);
        assertEquals(40, all.get(1).keys.length);
        assertTrue(ways.wholes(end(start(), 0.6)).isEmpty());
    }

    @Test
    public void aBrokenFileStartsEmpty() throws IOException {
        Files.createDirectories(file.getParent());
        Files.write(file, new byte[]{1, 2, 3});
        assertTrue(again().all().isEmpty());
    }

    @Test
    public void whatNoPressUsedForLongestIsDroppedFirst() throws IOException {
        KnownWays old = KnownWays.open(file, world, start());
        KnownLeg root = old.root(start(), PLACE);
        for (int i = 0; i < KnownFile.MOST_LEGS; i++) {
            old.after(root, new int[]{i}, new float[1], Collections.<KnownClick>emptyList(), start(), PLACE);
        }
        old.write();
        KnownWays now = again();
        KnownLeg fresh = now.after(now.root(start(), PLACE), new int[]{-7}, new float[1], Collections.<KnownClick>emptyList(), start(), PLACE);
        now.write();
        List<KnownLeg> all = again().all();
        assertEquals(KnownFile.MOST_LEGS, all.size());
        assertTrue(all.stream().anyMatch(leg -> leg.keys.length > 0 && leg.keys[0] == fresh.keys[0]));
    }

    @Test
    public void everyWorldHasItsOwnFile() {
        File saves = folder.getRoot();
        assertNotEquals(KnownWays.file(saves.toPath(), "a/b"), KnownWays.file(saves.toPath(), "a b"));
        assertTrue(KnownWays.file(saves.toPath(), "a/b").startsWith(saves.toPath().toAbsolutePath()));
    }
}
