package de.legoshi.parkourcalc.core.activity;

import com.google.gson.Gson;
import de.legoshi.parkourcalc.core.save.SaveFile;
import de.legoshi.parkourcalc.core.sim.BlockOverride;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

final class TasDiff {

    private static final int MOST_LINES = 8;
    private static final Set<String> TOLD_ELSEWHERE = new HashSet<>(Arrays.asList(
            "ticks", "result", "selectedBlocks", "seed", "deviation", "deviationKind"));

    private TasDiff() {
    }

    static List<String> of(SaveFile before, SaveFile after) {
        List<String> lines = new ArrayList<>();
        fields("start", before.start, after.start, Collections.singleton("resume"), lines);
        Shift shift = rows(orEmpty(before.rows), orEmpty(after.rows), lines);
        overrides(orEmpty(before.blockOverrides), orEmpty(after.blockOverrides), shift, lines);
        SaveFile.AngleSolver a = before.angleSolver == null ? new SaveFile.AngleSolver() : before.angleSolver;
        SaveFile.AngleSolver b = after.angleSolver == null ? new SaveFile.AngleSolver() : after.angleSolver;
        constraints(orEmpty(a.ticks), orEmpty(b.ticks), shift, lines);
        fields("solver", a, b, TOLD_ELSEWHERE, lines);
        return capped(lines);
    }

    static String quietChanges(SaveFile before, SaveFile after) {
        Gson gson = new Gson();
        List<String> names = new ArrayList<>();
        if (before.angleSolver != null && after.angleSolver != null) {
            for (Field field : SaveFile.AngleSolver.class.getFields()) {
                if (Modifier.isStatic(field.getModifiers())) continue;
                if (!gson.toJson(get(field, before.angleSolver)).equals(gson.toJson(get(field, after.angleSolver)))) names.add("solver " + field.getName());
            }
        }
        return names.isEmpty() ? "something this log does not follow" : String.join(", ", names);
    }

    private static final class Shift {

        static final Shift NONE = new Shift(0, 0, 0);

        final int from;
        final int gone;
        final int by;

        Shift(int from, int gone, int by) {
            this.from = from;
            this.gone = gone;
            this.by = by;
        }

        int of(int tick) {
            return tick >= from + gone ? tick + by : tick;
        }

        boolean removes(int tick) {
            return tick >= from && tick < from + gone;
        }
    }

    private static List<String> capped(List<String> lines) {
        if (lines.size() <= MOST_LINES) return lines;
        List<String> first = new ArrayList<>(lines.subList(0, MOST_LINES));
        first.add("and " + (lines.size() - MOST_LINES) + " more changes");
        return first;
    }

    private static <T> List<T> orEmpty(List<T> list) {
        return list == null ? Collections.<T>emptyList() : list;
    }

    private static Shift rows(List<SaveFile.Row> a, List<SaveFile.Row> b, List<String> lines) {
        int least = Math.min(a.size(), b.size());
        int head = 0;
        while (head < least && change(a.get(head), b.get(head)) == null) head++;
        int tail = 0;
        while (tail < least - head && change(a.get(a.size() - 1 - tail), b.get(b.size() - 1 - tail)) == null) tail++;
        int gone = a.size() - head - tail;
        int come = b.size() - head - tail;
        if (gone == 0 && come == 0) return Shift.NONE;
        if (gone == come) {
            sameLength(a, b, head, head + gone, lines);
            return Shift.NONE;
        }
        String total = ", now " + ticks(b.size());
        if (gone == 0) lines.add("added " + range(head, head + come) + " (" + ticks(come) + "): " + inputs(b, head, head + come) + total);
        else if (come == 0) lines.add("removed " + range(head, head + gone) + " (" + ticks(gone) + ")" + total);
        else lines.add("replaced " + range(head, head + gone) + " (" + ticks(gone) + ") by " + ticks(come) + total);
        return new Shift(head, gone, come - gone);
    }

    private static void sameLength(List<SaveFile.Row> a, List<SaveFile.Row> b, int from, int to, List<String> lines) {
        int start = from;
        String running = null;
        for (int i = from; i <= to; i++) {
            String now = i < to ? change(a.get(i), b.get(i)) : null;
            if (Objects.equals(now, running) && i < to) continue;
            if (running != null) lines.add(range(start, i) + ": " + (i - start == 1 ? single(a.get(start), b.get(start)) : running));
            running = now;
            start = i;
        }
    }

    static String change(SaveFile.Row a, SaveFile.Row b) {
        StringBuilder text = new StringBuilder();
        if (!a.keys.equals(b.keys)) {
            for (String key : b.keys) if (!a.keys.contains(key)) text.append(" +").append(key);
            for (String key : a.keys) if (!b.keys.contains(key)) text.append(" -").append(key);
        }
        if (!Objects.equals(a.yaw, b.yaw) || a.yawLocked != b.yawLocked) text.append(" facing");
        if (!Objects.equals(a.pitch, b.pitch) || a.pitchLocked != b.pitchLocked) text.append(" pitch");
        if (a.speedAmplifier != b.speedAmplifier || a.jumpBoostAmplifier != b.jumpBoostAmplifier
                || a.slownessAmplifier != b.slownessAmplifier || !Objects.equals(a.effects, b.effects)) text.append(" effects");
        if (a.hotbarSlot != b.hotbarSlot) text.append(" hotbar slot ").append(b.hotbarSlot);
        if (a.teleport != b.teleport || a.teleportX != b.teleportX || a.teleportY != b.teleportY || a.teleportZ != b.teleportZ) text.append(" teleport");
        if (a.onejumpKeys != b.onejumpKeys || a.onejumpFace != b.onejumpFace || a.onejumpLand != b.onejumpLand
                || !Objects.equals(a.onejumpOptional, b.onejumpOptional)) text.append(" onejump marks");
        return text.length() == 0 ? null : text.substring(1);
    }

    private static String single(SaveFile.Row a, SaveFile.Row b) {
        String text = change(a, b);
        if (text == null) return "";
        if (!Objects.equals(a.yaw, b.yaw) || a.yawLocked != b.yawLocked) {
            text += ", facing " + angle(a.yaw, a.yawLocked) + " to " + angle(b.yaw, b.yawLocked);
        }
        if (!Objects.equals(a.pitch, b.pitch) || a.pitchLocked != b.pitchLocked) {
            text += ", pitch " + angle(a.pitch, a.pitchLocked) + " to " + angle(b.pitch, b.pitchLocked);
        }
        return text;
    }

    private static String angle(Float value, boolean locked) {
        if (value == null) return "none";
        return String.format(Locale.ROOT, locked ? "%.4f (locked)" : "turn %.4f", value);
    }

    private static String inputs(List<SaveFile.Row> rows, int from, int to) {
        StringBuilder text = new StringBuilder();
        int start = from;
        int groups = 0;
        for (int i = from + 1; i <= to; i++) {
            if (i < to && rows.get(i).keys.equals(rows.get(start).keys)) continue;
            if (groups++ == 6) return text.append(", ...").toString();
            String keys = rows.get(start).keys.isEmpty() ? "no keys" : String.join("+", rows.get(start).keys);
            text.append(text.length() == 0 ? "" : ", ").append(i - start).append("x ").append(keys);
            start = i;
        }
        return text.toString();
    }

    private static void overrides(List<SaveFile.BlockOverride> a, List<SaveFile.BlockOverride> b, Shift shift, List<String> lines) {
        Map<String, Integer> counts = new TreeMap<>();
        for (SaveFile.BlockOverride row : a) counts.merge(override(row, shift), -1, Integer::sum);
        for (SaveFile.BlockOverride row : b) counts.merge(override(row, Shift.NONE), 1, Integer::sum);
        for (Map.Entry<String, Integer> entry : counts.entrySet()) {
            if (entry.getValue() != 0) lines.add("block override " + (entry.getValue() > 0 ? "added: " : "gone: ") + entry.getKey());
        }
    }

    private static String override(SaveFile.BlockOverride row, Shift shift) {
        String end = row.endTick == BlockOverride.NO_END ? "stays" : "to T" + (shift.of(row.endTick - 1) + 1);
        String when = row.startTick >= BlockOverride.WAITS ? "waits for Route" : "from T" + (shift.of(row.startTick - 1) + 1) + " " + end;
        return row.block + " at " + row.x + " " + row.y + " " + row.z + ", " + when
                + (row.placedBy == null ? "" : ", by " + row.placedBy) + (row.button == null ? "" : " " + Arrays.toString(row.button));
    }

    private static void constraints(List<SaveFile.Tick> a, List<SaveFile.Tick> b, Shift shift, List<String> lines) {
        Map<Integer, String> before = constraintTexts(a, shift);
        Map<Integer, String> after = constraintTexts(b, Shift.NONE);
        Set<Integer> ticks = new TreeSet<>(before.keySet());
        ticks.addAll(after.keySet());
        for (int tick : ticks) {
            String was = before.get(tick);
            String is = after.get(tick);
            if (Objects.equals(was, is)) continue;
            lines.add("constraints T" + (tick + 1) + ": " + (is == null ? "removed " + was : was == null ? "added " + is : was + " became " + is));
        }
    }

    private static Map<Integer, String> constraintTexts(List<SaveFile.Tick> ticks, Shift shift) {
        Map<Integer, String> texts = new HashMap<>();
        for (SaveFile.Tick tick : ticks) {
            if (shift.removes(tick.tick)) continue;
            List<String> parts = new ArrayList<>();
            for (SaveFile.Constraint c : orEmpty(tick.constraints)) parts.add(constraint(c, shift));
            if (tick.override != null) {
                List<String> states = new ArrayList<>();
                values(tick.override, states);
                if (!states.isEmpty()) parts.add("state " + String.join(" ", states));
            }
            if (!parts.isEmpty()) texts.put(shift.of(tick.tick), String.join(" & ", parts));
        }
        return texts;
    }

    private static String constraint(SaveFile.Constraint c, Shift shift) {
        String text = c.range ? field(c) + " in " + (c.loInclusive ? "[" : "(") + number(c.lo) + ", " + number(c.hi) + (c.hiInclusive ? "]" : ")")
                : field(c) + " " + sign(String.valueOf(c.op)) + " " + number(c.value);
        return text + (c.refTick == null ? "" : " against T" + (shift.of(c.refTick) + 1)) + (c.vsDz ? " against dZ" : "") + (c.disabled ? " (off)" : "");
    }

    private static String field(SaveFile.Constraint c) {
        String name = String.valueOf(c.field);
        return name.startsWith("D") ? "d" + name.substring(1) : name;
    }

    private static String sign(String op) {
        switch (op) {
            case "EQ": return "=";
            case "LE": return "<=";
            case "GE": return ">=";
            case "LT": return "<";
            case "GT": return ">";
            default: return op;
        }
    }

    private static String number(double value) {
        return Double.isNaN(value) || Double.isInfinite(value) ? String.valueOf(value)
                : BigDecimal.valueOf(value).setScale(6, RoundingMode.HALF_UP).stripTrailingZeros().toPlainString();
    }

    private static void values(Object holder, List<String> out) {
        for (Field field : holder.getClass().getFields()) {
            Object value = get(field, holder);
            if (value == null || value instanceof Collection && ((Collection<?>) value).isEmpty()) continue;
            if (value instanceof List && ((List<?>) value).get(0) instanceof SaveFile.Dose) {
                List<String> doses = new ArrayList<>();
                for (Object dose : (List<?>) value) doses.add(((SaveFile.Dose) dose).potion + " " + ((SaveFile.Dose) dose).level);
                value = doses;
            }
            out.add(field.getName() + "=" + value);
        }
    }

    static void fields(String what, Object a, Object b, Set<String> without, List<String> lines) {
        if (a == null || b == null) return;
        for (Field field : a.getClass().getFields()) {
            if (Modifier.isStatic(field.getModifiers()) || without.contains(field.getName())) continue;
            Object was = get(field, a);
            Object is = get(field, b);
            if (!text(was).equals(text(is))) lines.add(what + " " + field.getName() + ": " + text(was) + " to " + text(is));
        }
    }

    static String text(Object value) {
        if (value == null) return "none";
        if (value instanceof SaveFile.SolveBudget) {
            List<String> parts = new ArrayList<>();
            values(value, parts);
            return String.join(" ", parts);
        }
        if (!value.getClass().isArray()) return String.valueOf(value);
        List<String> parts = new ArrayList<>();
        for (int i = 0; i < Array.getLength(value); i++) parts.add(element(Array.get(value, i)));
        return String.join(" ", parts);
    }

    private static String element(Object value) {
        return value instanceof Double ? number((Double) value) : String.valueOf(value);
    }

    private static Object get(Field field, Object from) {
        try {
            return field.get(from);
        } catch (IllegalAccessException e) {
            return null;
        }
    }

    static String range(int from, int to) {
        return to - from <= 1 ? "T" + (from + 1) : "T" + (from + 1) + "-T" + to;
    }

    static String ticks(int count) {
        return count == 1 ? "1 tick" : String.format(Locale.ROOT, "%,d ticks", count);
    }
}
