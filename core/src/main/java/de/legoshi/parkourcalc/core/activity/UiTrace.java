package de.legoshi.parkourcalc.core.activity;

import imgui.ImGuiIO;
import imgui.flag.ImGuiHoveredFlags;
import imgui.flag.ImGuiKey;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

final class UiTrace {

    private static final int BUTTONS = 3;
    private static final String[] CLICKS = {"", "right click ", "middle click "};
    private static final int WINDOW_FLAGS = ImGuiHoveredFlags.ChildWindows
            | ImGuiHoveredFlags.AllowWhenBlockedByPopup | ImGuiHoveredFlags.AllowWhenBlockedByActiveItem;
    private static final float DRAG_PIXELS = 12f;
    private static final float TITLE_PIXELS = 40f;
    private static final long SCROLL_REST_NANOS = 700_000_000L;
    private static final long TIP_NANOS = 1_200_000_000L;
    private static final int MOST_TIP_CHARS = 90;
    private static final int[] KEYS = {ImGuiKey.Delete, ImGuiKey.Insert, ImGuiKey.Enter, ImGuiKey.Escape};
    private static final String[] KEY_NAMES = {"Delete", "Insert", "Enter", "Escape"};
    private static final String[] SILENT = {"hud", "warmup", "keystrokes", "tooltip"};

    boolean probing;
    boolean typing;
    int row;
    String nextName;
    boolean nextOff;

    private final List<String> windows = new ArrayList<>();
    private final Map<String, String> readable = new HashMap<>();
    private Set<String> open = new LinkedHashSet<>();
    private Set<String> openNow = new LinkedHashSet<>();
    private boolean activeBefore;
    private int button = -1;
    private boolean releasing;
    private float pressX;
    private float pressY;
    private long pressedAt;
    private boolean dragging;
    private String pressLabel;
    private String pressId;
    private String hitId;
    private String hitName;
    private String hitWindow;
    private int hitRow;
    private boolean hitDisabled;
    private String hitText;
    private String under;
    private float underX;
    private float underY;
    private float underW;
    private float underH;
    private String pressWindow;
    private float windowX;
    private float windowY;
    private float windowW;
    private float windowH;
    private String held = "";
    private float scrolled;
    private int scrollSteps;
    private String scrollWindow;
    private long scrolledAt;
    private String tip;
    private long tipSince;
    private boolean tipShown;
    private boolean tipSaid;
    private String keysNow = "";

    void begin() {
        if (!ActivityLog.isOn()) return;
        ImGuiIO io = imgui.ImGui.getIO();
        boolean active = imgui.ImGui.isAnyItemActive();
        typing = active || activeBefore;
        activeBefore = active;
        windows.clear();
        openNow.clear();
        row = 0;
        nextName = null;
        hitName = null;
        hitId = null;
        hitText = null;
        hitWindow = null;
        under = null;
        keysNow = "";
        tipShown = false;
        button = -1;
        releasing = false;
        for (int i = 0; i < BUTTONS && button < 0; i++) {
            if (imgui.ImGui.isMouseClicked(i)) button = i;
        }
        float x = io.getMousePosX();
        float y = io.getMousePosY();
        if (button >= 0) {
            held = (io.getKeyCtrl() ? "Ctrl+" : "") + (io.getKeyShift() ? "Shift+" : "") + (io.getKeyAlt() ? "Alt+" : "");
            pressX = x;
            pressY = y;
            pressedAt = System.nanoTime();
            dragging = true;
        } else if (dragging && imgui.ImGui.isMouseReleased(0)) {
            dragging = false;
            releasing = Math.abs(x - pressX) + Math.abs(y - pressY) > DRAG_PIXELS;
        }
        float wheel = io.getMouseWheel();
        if (wheel != 0f) {
            scrolled += wheel;
            scrollSteps++;
            scrolledAt = System.nanoTime();
        }
        probing = button >= 0 || releasing || wheel != 0f;
    }

    void end() {
        if (!ActivityLog.isOn()) return;
        long now = System.nanoTime();
        if (button >= 0) sayClick();
        else if (releasing) sayDrag(now);
        if (probing && scrolledAt != 0L && now - scrolledAt < SCROLL_REST_NANOS && under != null) scrollWindow = under;
        if (scrolledAt != 0L && now - scrolledAt > SCROLL_REST_NANOS) sayScroll();
        sayTip(now);
        sayWindows();
        probing = false;
    }

    private void sayClick() {
        String text;
        pressId = hitId;
        if (hitName != null) {
            text = held + CLICKS[button] + quoted(hitName) + at(hitRow) + in(hitWindow) + (hitDisabled ? ", greyed out" : "");
            pressLabel = hitName;
        } else if (hitText != null) {
            text = held + CLICKS[button] + "on the text " + quoted(hitText) + in(hitWindow);
            pressLabel = hitText;
        } else {
            pressLabel = null;
            if (under == null && windows.isEmpty() && open.isEmpty()) return;
            Set<String> opened = new LinkedHashSet<>(openNow);
            opened.removeAll(open);
            String place = under == null ? "outside of every window" : pressY - underY < TITLE_PIXELS ? "the title bar of " + under : "on no button" + in(under);
            text = held + CLICKS[button] + (opened.isEmpty() ? place + String.format(Locale.ROOT, " (%.0f, %.0f)", pressX, pressY)
                    : "menu " + quoted(String.join(", ", opened)) + in(under));
        }
        pressWindow = under;
        windowX = underX;
        windowY = underY;
        windowW = underW;
        windowH = underH;
        ActivityLog.add("click", text);
    }

    private void sayDrag(long now) {
        if (under != null && under.equals(pressWindow)) {
            boolean resized = underW != windowW || underH != windowH;
            if (resized || underX != windowX || underY != windowY) {
                ActivityLog.add("window", String.format(Locale.ROOT, "%s %s to %.0f, %.0f, size %.0f x %.0f",
                        resized ? "resized" : "moved", under, underX, underY, underW, underH));
                return;
            }
        }
        String target = hitName == null ? under == null ? "outside of every window" : in(under).substring(1)
                : "at " + quoted(hitName) + at(hitRow) + in(hitWindow);
        ActivityLog.add("drag", String.format(Locale.ROOT, "%sended %s after %.1f s",
                pressLabel == null ? "" : "from " + quoted(pressLabel) + ", ", target, (now - pressedAt) / 1.0e9));
    }

    private void sayScroll() {
        ActivityLog.add("scroll", String.format(Locale.ROOT, "%d steps %s%s", scrollSteps, scrolled < 0f ? "down" : "up", in(scrollWindow)));
        scrolled = 0f;
        scrollSteps = 0;
        scrollWindow = null;
        scrolledAt = 0L;
    }

    private void sayTip(long now) {
        if (!tipShown) {
            tip = null;
        } else if (!tipSaid && now - tipSince > TIP_NANOS) {
            tipSaid = true;
            String line = tip.replace('\n', ' ');
            ActivityLog.add("tooltip", "reads " + quoted(line.length() > MOST_TIP_CHARS ? line.substring(0, MOST_TIP_CHARS) + "..." : line));
        }
    }

    private void sayWindows() {
        if (openNow.equals(open)) return;
        Set<String> opened = new LinkedHashSet<>(openNow);
        opened.removeAll(open);
        Set<String> closed = new LinkedHashSet<>(open);
        closed.removeAll(openNow);
        if (!opened.isEmpty()) ActivityLog.add("window", "open: " + String.join(", ", opened));
        if (!closed.isEmpty()) ActivityLog.add("window", "closed: " + String.join(", ", closed));
        Set<String> last = open;
        open = openNow;
        openNow = last;
    }

    void push(String id) {
        if (!ActivityLog.isOn()) return;
        String name = readable(id);
        windows.add(name);
        for (String silent : SILENT) {
            if (name.contains(silent)) return;
        }
        openNow.add(name);
    }

    void pop() {
        if (!windows.isEmpty()) windows.remove(windows.size() - 1);
    }

    void window() {
        if (probing && !windows.isEmpty() && imgui.ImGui.isWindowHovered(WINDOW_FLAGS)) {
            under = windows.get(windows.size() - 1);
            underX = imgui.ImGui.getWindowPosX();
            underY = imgui.ImGui.getWindowPosY();
            underW = imgui.ImGui.getWindowWidth();
            underH = imgui.ImGui.getWindowHeight();
        }
    }

    void closedByX(String id) {
        ActivityLog.add("click", "the X of " + readable(id));
    }

    String takeName(String label) {
        String name = nextName == null ? readable(label) : nextName;
        nextName = null;
        nextOff = false;
        return name;
    }

    void hit(String id, String name, boolean disabled) {
        hitId = id;
        hitName = name;
        hitRow = row;
        hitDisabled = disabled;
        hitWindow = windows.isEmpty() ? null : windows.get(windows.size() - 1);
    }

    void hitText(String text) {
        hitText = text;
        hitWindow = windows.isEmpty() ? null : windows.get(windows.size() - 1);
    }

    void fired(String label) {
        if (!ActivityLog.isOn() || label.equals(hitId) || label.equals(pressId)) return;
        ActivityLog.add("chosen", quoted(readable(label)) + at(row));
    }

    void value(String label, String value) {
        ActivityLog.add("value", quoted(readable(label)) + at(row) + " = " + (value == null ? "" : value.trim()));
    }

    void key(int key) {
        if (!ActivityLog.isOn()) return;
        for (int i = 0; i < KEYS.length; i++) {
            if (imgui.ImGui.getKeyIndex(KEYS[i]) != key || keysNow.contains(KEY_NAMES[i])) continue;
            keysNow += KEY_NAMES[i];
            ActivityLog.add("key", KEY_NAMES[i] + (windows.isEmpty() ? "" : in(windows.get(windows.size() - 1))));
        }
    }

    void tip(String text) {
        if (!ActivityLog.isOn() || text == null) return;
        tipShown = true;
        if (text.equals(tip)) return;
        tip = text;
        tipSince = System.nanoTime();
        tipSaid = false;
    }

    private String readable(String id) {
        if (id == null) return "?";
        String known = readable.get(id);
        if (known != null) return known;
        if (readable.size() > 4000) readable.clear();
        String name = readableOf(id);
        readable.put(id, name);
        return name;
    }

    static String readableOf(String id) {
        int cut = id.indexOf("##");
        String shown = cut < 0 ? id : id.substring(0, cut);
        if (!shown.trim().isEmpty()) return shown.trim();
        String hidden = id.substring(cut).replace("#", "").replace('_', ' ').replace(" window", "").trim();
        return hidden.isEmpty() ? "unnamed" : hidden;
    }

    private static String quoted(String name) {
        return '"' + name + '"';
    }

    private static String at(int row) {
        return row > 0 ? " at T" + row : row < 0 ? " in row " + -row : "";
    }

    private static String in(String window) {
        return window == null ? "" : " in " + window;
    }
}
