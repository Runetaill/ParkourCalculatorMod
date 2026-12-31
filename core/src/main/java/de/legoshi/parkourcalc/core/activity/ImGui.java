package de.legoshi.parkourcalc.core.activity;

import imgui.callback.ImGuiInputTextCallback;
import imgui.flag.ImGuiHoveredFlags;
import imgui.type.ImBoolean;
import imgui.type.ImDouble;
import imgui.type.ImFloat;
import imgui.type.ImInt;
import imgui.type.ImString;

import java.util.Locale;

public class ImGui extends imgui.ImGui {

    private static final int ITEM_FLAGS = ImGuiHoveredFlags.AllowWhenBlockedByActiveItem;

    private static final UiTrace trace = new UiTrace();

    public static void beginTrace() {
        trace.begin();
    }

    public static void endTrace() {
        trace.end();
    }

    public static void row(int number) {
        trace.row = number;
    }

    public static void name(String text) {
        if (trace.probing) trace.nextName = text;
    }

    public static void name(String text, boolean enabled) {
        name(text);
        trace.nextOff = !enabled;
    }

    public static void entry(int number) {
        trace.row = -number;
    }

    public static void tip(String text) {
        trace.tip(text);
    }

    private static void item(String label) {
        if (!trace.probing) return;
        boolean off = trace.nextOff;
        String name = trace.takeName(label);
        if (!imgui.ImGui.isItemHovered(ITEM_FLAGS | ImGuiHoveredFlags.AllowWhenDisabled)) return;
        trace.hit(label, name, off || !imgui.ImGui.isItemHovered(ITEM_FLAGS));
    }

    private static boolean pressed(String label, boolean result) {
        item(label);
        if (result) trace.fired(label);
        return result;
    }

    private static boolean edited(String label, boolean result, Object holder) {
        item(label);
        if (trace.typing && imgui.ImGui.isItemDeactivatedAfterEdit()) trace.value(label, String.valueOf(holder));
        return result;
    }

    private static boolean chosen(String label, boolean result, String value) {
        item(label);
        if (result) trace.value(label, value);
        return result;
    }

    private static String shown(float value) {
        return String.format(Locale.ROOT, "%.4f", value).replaceAll("\\.?0+$", "");
    }

    public static boolean begin(String title) {
        trace.push(title);
        return imgui.ImGui.begin(title);
    }

    public static boolean begin(String title, int flags) {
        trace.push(title);
        return imgui.ImGui.begin(title, flags);
    }

    public static boolean begin(String title, ImBoolean open, int flags) {
        trace.push(title);
        boolean before = open != null && open.get();
        boolean visible = imgui.ImGui.begin(title, open, flags);
        if (before && !open.get()) trace.closedByX(title);
        return visible;
    }

    public static void end() {
        trace.window();
        imgui.ImGui.end();
        trace.pop();
    }

    private static boolean popup(String id, boolean open) {
        if (open) trace.push(id);
        return open;
    }

    public static boolean beginPopup(String id) {
        return popup(id, imgui.ImGui.beginPopup(id));
    }

    public static boolean beginPopupModal(String id, int flags) {
        return popup(id, imgui.ImGui.beginPopupModal(id, flags));
    }

    public static boolean beginPopupContextItem(String id) {
        return popup(id, imgui.ImGui.beginPopupContextItem(id));
    }

    public static void endPopup() {
        trace.window();
        imgui.ImGui.endPopup();
        trace.pop();
    }

    public static boolean beginMenu(String label) {
        boolean open = imgui.ImGui.beginMenu(label);
        if (!open) item(label);
        return popup(label, open);
    }

    public static boolean beginMenu(String label, boolean enabled) {
        boolean open = imgui.ImGui.beginMenu(label, enabled);
        if (!open) item(label);
        return popup(label, open);
    }

    public static void endMenu() {
        trace.window();
        imgui.ImGui.endMenu();
        trace.pop();
    }

    public static boolean beginTabItem(String label) {
        boolean open = imgui.ImGui.beginTabItem(label);
        item(label);
        return open;
    }

    public static void tableHeader(String label) {
        imgui.ImGui.tableHeader(label);
        item(label);
    }

    public static void text(String text) {
        imgui.ImGui.text(text);
        if (trace.probing && imgui.ImGui.isItemHovered(ITEM_FLAGS)) trace.hitText(text);
    }

    public static boolean button(String label) {
        return pressed(label, imgui.ImGui.button(label));
    }

    public static boolean button(String label, float width, float height) {
        return pressed(label, imgui.ImGui.button(label, width, height));
    }

    public static boolean invisibleButton(String id, float width, float height) {
        return pressed(id, imgui.ImGui.invisibleButton(id, width, height));
    }

    public static boolean invisibleButton(String id, float width, float height, int flags) {
        return pressed(id, imgui.ImGui.invisibleButton(id, width, height, flags));
    }

    public static boolean selectable(String label, boolean selected) {
        return pressed(label, imgui.ImGui.selectable(label, selected));
    }

    public static boolean selectable(String label, boolean selected, int flags) {
        return pressed(label, imgui.ImGui.selectable(label, selected, flags));
    }

    public static boolean selectable(String label, boolean selected, int flags, float width, float height) {
        return pressed(label, imgui.ImGui.selectable(label, selected, flags, width, height));
    }

    public static boolean menuItem(String label) {
        return pressed(label, imgui.ImGui.menuItem(label));
    }

    public static boolean menuItem(String label, String shortcut) {
        return pressed(label, imgui.ImGui.menuItem(label, shortcut));
    }

    public static boolean menuItem(String label, String shortcut, boolean selected) {
        return pressed(label, imgui.ImGui.menuItem(label, shortcut, selected));
    }

    public static boolean menuItem(String label, String shortcut, boolean selected, boolean enabled) {
        return pressed(label, imgui.ImGui.menuItem(label, shortcut, selected, enabled));
    }

    public static boolean checkbox(String label, boolean active) {
        return chosen(label, imgui.ImGui.checkbox(label, active), active ? "off" : "on");
    }

    public static boolean checkbox(String label, ImBoolean active) {
        boolean changed = imgui.ImGui.checkbox(label, active);
        return chosen(label, changed, changed && active.get() ? "on" : "off");
    }

    public static boolean combo(String label, ImInt current, String[] items) {
        boolean changed = imgui.ImGui.combo(label, current, items);
        int index = current.get();
        return chosen(label, changed, index >= 0 && index < items.length ? items[index] : "nothing");
    }

    public static boolean beginCombo(String label, String preview, int flags) {
        boolean open = imgui.ImGui.beginCombo(label, preview, flags);
        if (!open) item(label);
        return popup(label, open);
    }

    public static void endCombo() {
        trace.window();
        imgui.ImGui.endCombo();
        trace.pop();
    }

    public static boolean inputText(String label, ImString text) {
        return edited(label, imgui.ImGui.inputText(label, text), text);
    }

    public static boolean inputText(String label, ImString text, int flags) {
        return edited(label, imgui.ImGui.inputText(label, text, flags), text);
    }

    public static boolean inputText(String label, ImString text, int flags, ImGuiInputTextCallback callback) {
        return edited(label, imgui.ImGui.inputText(label, text, flags, callback), text);
    }

    public static boolean inputTextWithHint(String label, String hint, ImString text) {
        return edited(label, imgui.ImGui.inputTextWithHint(label, hint, text), text);
    }

    public static boolean inputTextWithHint(String label, String hint, ImString text, int flags) {
        return edited(label, imgui.ImGui.inputTextWithHint(label, hint, text, flags), text);
    }

    public static boolean inputInt(String label, ImInt value) {
        return edited(label, imgui.ImGui.inputInt(label, value), value);
    }

    public static boolean inputInt(String label, ImInt value, int step) {
        return edited(label, imgui.ImGui.inputInt(label, value, step), value);
    }

    public static boolean inputInt(String label, ImInt value, int step, int fastStep) {
        return edited(label, imgui.ImGui.inputInt(label, value, step, fastStep), value);
    }

    public static boolean inputFloat(String label, ImFloat value) {
        return edited(label, imgui.ImGui.inputFloat(label, value), value);
    }

    public static boolean inputFloat(String label, ImFloat value, float step, float fastStep, String format) {
        return edited(label, imgui.ImGui.inputFloat(label, value, step, fastStep, format), value);
    }

    public static boolean inputDouble(String label, ImDouble value) {
        return edited(label, imgui.ImGui.inputDouble(label, value), value);
    }

    public static boolean inputDouble(String label, ImDouble value, double step, double fastStep, String format) {
        return edited(label, imgui.ImGui.inputDouble(label, value, step, fastStep, format), value);
    }

    public static boolean sliderInt(String label, int[] value, int least, int most, String format) {
        boolean changed = imgui.ImGui.sliderInt(label, value, least, most, format);
        item(label);
        if (trace.typing && imgui.ImGui.isItemDeactivatedAfterEdit()) trace.value(label, String.valueOf(value[0]));
        return changed;
    }

    public static boolean sliderFloat(String label, float[] value, float least, float most, String format) {
        boolean changed = imgui.ImGui.sliderFloat(label, value, least, most, format);
        item(label);
        if (trace.typing && imgui.ImGui.isItemDeactivatedAfterEdit()) trace.value(label, shown(value[0]));
        return changed;
    }

    public static boolean colorEdit4(String label, float[] color) {
        return color(label, imgui.ImGui.colorEdit4(label, color), color);
    }

    public static boolean colorEdit4(String label, float[] color, int flags) {
        return color(label, imgui.ImGui.colorEdit4(label, color, flags), color);
    }

    private static boolean color(String label, boolean changed, float[] color) {
        item(label);
        if (trace.typing && imgui.ImGui.isItemDeactivatedAfterEdit()) {
            trace.value(label, shown(color[0]) + " " + shown(color[1]) + " " + shown(color[2]) + " " + shown(color[3]));
        }
        return changed;
    }

    public static boolean isKeyPressed(int key, boolean repeat) {
        boolean down = imgui.ImGui.isKeyPressed(key, repeat);
        if (down) trace.key(key);
        return down;
    }

    public static boolean isKeyPressed(int key) {
        boolean down = imgui.ImGui.isKeyPressed(key);
        if (down) trace.key(key);
        return down;
    }
}
