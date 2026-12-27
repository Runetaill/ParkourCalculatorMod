package de.legoshi.parkourcalc.core.route;

import de.legoshi.parkourcalc.core.route.RouteRows.Played;
import de.legoshi.parkourcalc.core.route.button.ClickViews;
import de.legoshi.parkourcalc.core.route.button.LateBlocks;
import de.legoshi.parkourcalc.core.route.model.FastPlayer;
import de.legoshi.parkourcalc.core.route.model.FastWorld;
import de.legoshi.parkourcalc.core.route.model.PressedBlocks;
import de.legoshi.parkourcalc.core.sim.BlockOverride;
import de.legoshi.parkourcalc.core.ui.InputRow;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class RowsClicks {

    private static final int RAMP = 12;

    final ClickViews views;
    final int behind;
    private final List<InputRow> old;
    private final double[] pitches;
    private final LateBlocks late;
    private String lost;

    private RowsClicks(RouteAsk ask, FastPlayer origin, FastWorld[] worlds) {
        old = ask.old;
        pitches = RouteRows.pitches(ask.pitch, old);
        views = new ClickViews(ask.blocks.stream().anyMatch(o -> PressedBlocks.isPiston(o.block)) ? worlds : null);
        Played played = RouteRows.play(old, origin, worlds);
        int last = -1;
        for (int i = 0; i < old.size(); i++) {
            if (!RouteRows.clicks(old.get(i))) continue;
            last = i;
            boolean right = old.get(i).isKeyActive(InputRow.Key.RIGHT_CLICK);
            if (!views.add(seen(ask, worlds, i), played.states[i], i, right, played.states[i].yaw, played.yaws[i], pitches[i]) && lost == null) {
                lost = String.format(Locale.ROOT, "Tick %d clicks no block, so its view can't be kept. Set Start after it or End before it", ask.first + i + 1);
            }
        }
        behind = old.size() - 1 - last;
        boolean plain = lost == null && ask.blocks.stream().noneMatch(o -> PressedBlocks.isPiston(o.block));
        late = plain ? new LateBlocks(worlds, ask.blocks, ask.first, old.size(), ask.goal()) : null;
        if (plain) {
            views.keeps(new LateBlocks(worlds, ask.blocks, ask.first, old.size(), ask.goal()), played.keys, played.states, played.yaws, Arrays.stream(views.ticks()).mapToDouble(tick -> pitches[tick]).toArray());
        }
    }

    private static FastWorld[] seen(RouteAsk ask, FastWorld[] worlds, int tick) {
        FastWorld before = worlds[Math.min(Math.max(0, tick - 1), worlds.length - 1)];
        FastWorld now = worlds[Math.min(tick, worlds.length - 1)];
        if (now == before) return new FastWorld[]{now};
        FastWorld out = now.copy();
        for (BlockOverride o : ask.blocks) {
            for (int y = o.y; o.startTick == ask.first + tick + 1 && y <= o.y + (o.block.contains("_door[") ? 1 : 0); y++) out.set(o.x, y, o.z, before.at(o.x, y, o.z));
        }
        return new FastWorld[]{out, before};
    }

    static RowsClicks of(RouteAsk ask, FastPlayer origin, FastWorld[] worlds) {
        return isIn(ask) ? new RowsClicks(ask, origin, worlds) : null;
    }

    static boolean isIn(RouteAsk ask) {
        return ask.smooths && ask.old.stream().anyMatch(RouteRows::clicks);
    }

    String lost() {
        return lost;
    }

    boolean isExact(Played played) {
        return late != null && !views.survives(late, played.keys, played.states, played.yaws);
    }

    boolean aims(List<InputRow> rows, Played played) {
        int[] ticks = views.ticks();
        double[] now = views.pitches(played.states, played.yaws);
        float[] off = new float[old.size()];
        for (int i = 0; i < ticks.length; i++) {
            if (Double.isNaN(now[i])) return false;
            int before = Math.min(RAMP, i == 0 ? RAMP : ticks[i] - ticks[i - 1]);
            int after = Math.min(RAMP, i + 1 == ticks.length ? RAMP : ticks[i + 1] - ticks[i]);
            for (int t = Math.max(0, ticks[i] - before + 1); t < Math.min(off.length, ticks[i] + after); t++) {
                double share = 1.0 - Math.abs(t - ticks[i]) / (double) (t < ticks[i] ? before : after);
                off[t] += (float) ((now[i] - pitches[ticks[i]]) * share * share * (3.0 - 2.0 * share));
            }
        }
        for (int t = 0; t < off.length; t++) {
            InputRow row = rows.get(t);
            InputRow was = old.get(t);
            row.setKeyActive(InputRow.Key.LEFT_CLICK, was.isKeyActive(InputRow.Key.LEFT_CLICK));
            row.setKeyActive(InputRow.Key.RIGHT_CLICK, was.isKeyActive(InputRow.Key.RIGHT_CLICK));
            boolean moved = off[t] != 0.0F || t > 0 && off[t - 1] != 0.0F;
            row.setPitchLocked(moved || was.isPitchLocked());
            row.setPitch(moved ? Float.valueOf((float) Math.max(-90.0, Math.min(90.0, pitches[t] + off[t]))) : was.getPitch());
        }
        return true;
    }
}
