package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.SlowSolverTests;
import de.legoshi.parkourcalc.core.render.GlowPen;
import de.legoshi.parkourcalc.core.render.Triangles;
import de.legoshi.parkourcalc.core.route.RouteSpan.Run;
import de.legoshi.parkourcalc.core.route.model.BlockKind;
import de.legoshi.parkourcalc.core.route.model.RouteSight;
import de.legoshi.parkourcalc.core.ui.BoxStyle;
import org.junit.Before;
import org.junit.Test;
import org.junit.experimental.categories.Category;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

@Category(SlowSolverTests.class)
public class RouteGlowTest extends RouteBench {

    private static final int[] NOTHING = {-1, -1};

    private RouteGlow glow;

    @Before
    public void glows() {
        glow = new RouteGlow(span, search, this, settings);
        glow.setClock(() -> now);
    }

    private void noWayUp() {
        settings.routeBudgetMs = 1500;
        int goal = mark(6.0);
        state.tickConstraints(goal).getConstraints().add(de.legoshi.parkourcalc.core.anglesolver.Constraint.range(
                de.legoshi.parkourcalc.core.anglesolver.Constraint.Field.Y, 3.0, 3.0, true, true));
    }

    private int strongest() {
        Triangles faces = new Triangles();
        glow.render(new GlowPen(faces, 0.0, 4.0, 6.0, Double.POSITIVE_INFINITY));
        return faces.corners.stream().mapToInt(corner -> corner >>> 24).max().orElse(0);
    }

    private List<Double> whites() {
        Triangles faces = new Triangles();
        glow.render(new GlowPen(faces, 0.0, 4.0, 6.0, Double.POSITIVE_INFINITY));
        List<Double> out = new ArrayList<Double>();
        for (int i = 0; i < faces.corners.size(); i++) {
            if ((faces.corners.get(i) & 0xFFFFFF) == 0xFFFFFF) for (double at : faces.places.get(i)) out.add(at);
        }
        return out;
    }

    private boolean draws(float[] color) {
        Triangles faces = new Triangles();
        glow.render(new GlowPen(faces, 0.0, 4.0, 6.0, Double.POSITIVE_INFINITY));
        int rgb = BoxStyle.rgb(color);
        return faces.corners.stream().anyMatch(corner -> (corner & 0xFFFFFF) == rgb);
    }

    @Test
    public void aLightRunsTheFoundRouteOnceThenTheTickBoxesAreBack() {
        assertFalse(glow.shown());
        int ticks = route(9.0);
        assertTrue(glow.shown());
        now += SECOND / 2;
        assertTrue(draws(settings.routeFound));
        assertArrayEquals(new int[]{search.insertedAt() + 1, search.insertedAt() + ticks}, glow.hidden());
        now += 6 * SECOND;
        assertFalse(glow.shown());
        assertArrayEquals(NOTHING, glow.hidden());
    }

    @Test
    public void theRowsAreDrawnWhileTheyAreSmoothed() {
        walk(24);
        for (int i = 2; i < 24; i++) inputs.get(i).setYaw(i % 2 == 0 ? 60f : -60f);
        span.setSpan(2, 20);
        now += 10 * SECOND;
        keys.click(Run.SMOOTH);
        assertTrue(box(), search.isRunning());
        assertArrayEquals(new int[]{3, 20}, glow.hidden());
        assertTrue(draws(settings.routeTurn));
        assertEquals(0xFF000000 | BoxStyle.rgb(settings.routeSmooth), glow.accentArgb());
        search.cancel();
        untilDone();
    }

    @Test
    public void theLastLookFadesWhenNoRouteIsFound() {
        noWayUp();
        searchToTheEnd();
        assertTrue(box(), glow.shown());
        now += 2 * SECOND;
        assertTrue(glow.shown());
        assertTrue(draws(settings.routeSearch));
        assertArrayEquals(NOTHING, glow.hidden());
        int full = strongest();
        now += 13 * SECOND / 10;
        assertTrue(glow.shown());
        assertTrue(strongest() < full);
        now += SECOND;
        assertFalse(glow.shown());
    }

    @Test
    public void triesWithClicksAreDrawnAndCounted() throws InterruptedException {
        ArrayWorldAccess.fill(world, 3, 0, 1, 4, 3, 2);
        world.set(3, 1, 0, BlockKind.of("minecraft:trapdoor", 0, 0.6F, new double[]{0, 0, 0, 1, 0.1875, 1}));
        search.setPressesButtons(() -> true, this::pitchAt);
        noWayUp();
        settings.routeBudgetMs = 60_000;
        now += 10 * SECOND;
        keys.press();
        RouteSight sight = null;
        while (search.isRunning() && (sight == null || sight.mostClicks == 0 || sight.presses.stream().noneMatch(one -> one.way.length > 3))) {
            search.poll();
            sight = search.sight();
            Thread.sleep(5L);
        }
        assertTrue(search.isRunning());
        assertTrue(sight.tries > 0L);
        double[] from = {stateAt(2).position.x, stateAt(2).position.y, stateAt(2).position.z};
        for (RouteSight.Press one : sight.presses) {
            assertArrayEquals(from, Arrays.copyOf(one.way, 3), 1.0e-3);
            assertEquals(0, one.clicks.length % 6);
        }
        assertTrue(glow.shown());
        now += SECOND;
        assertTrue(draws(settings.routeButton));
        assertTrue(keys.status(), keys.status().matches("Trying clicks [0-9]+s · [0-9,]+ (try|tries)( · closest [0-9.]+b)?"));
        assertTrue(box(), box().matches("(?s).*\nClicks: [0-9,]+ (try|tries) · up to [0-9]+ clicks?(\n.*)?"));
        List<Double> ball = whites();
        assertFalse(ball.isEmpty());
        for (int i = 0; i < 3 && search.isRunning(); i++) {
            sight = search.sight();
            while (search.isRunning() && search.sight() == sight) {
                search.poll();
                Thread.sleep(5L);
            }
            if (search.isRunning()) assertEquals(ball, whites());
        }
        search.cancel();
        untilDone();
        assertTrue(box(), box().contains("\nClicks: "));
    }

    @Test
    public void anEditTakesTheLastLookAway() {
        noWayUp();
        searchToTheEnd();
        assertTrue(box(), glow.shown());
        walk(inputs.size() + 1);
        now += SECOND;
        assertFalse(glow.shown());
    }

    @Test
    public void theLastLookFadesAfterStop() throws InterruptedException {
        noWayUp();
        settings.routeBudgetMs = 60_000;
        now += 10 * SECOND;
        keys.press();
        while (search.isRunning() && search.sight() == null) {
            search.poll();
            Thread.sleep(5L);
        }
        assertTrue(box(), glow.shown());
        search.cancel();
        untilDone();
        assertTrue(glow.shown());
        now += SECOND;
        assertFalse(glow.shown());
    }

    @Test
    public void theLastLookFadesWithTheWindowClosed() {
        noWayUp();
        settings.viewRoute = false;
        searchToTheEnd();
        assertTrue(glow.shown());
        now += 4 * SECOND;
        assertFalse(glow.shown());
    }

    @Test
    public void anotherTasTakesTheLastLookAway() {
        noWayUp();
        searchToTheEnd();
        assertTrue(box(), glow.shown());
        search.onDocumentReplaced();
        now += SECOND / 5;
        assertFalse(glow.shown());
    }

    @Test
    public void anotherWorldTakesARunningLookAway() throws InterruptedException {
        noWayUp();
        settings.routeBudgetMs = 60_000;
        now += 10 * SECOND;
        keys.press();
        while (search.isRunning() && search.sight() == null) {
            search.poll();
            Thread.sleep(5L);
        }
        assertTrue(box(), glow.shown());
        search.onWorldChange();
        assertFalse(glow.shown());
    }
}
