package de.legoshi.parkourcalc.core.route.hop;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

final class HopBrood {

    interface Step {
        void grow(HopBrood out);
    }

    static final class Late {
        private final HopShade after;
        private final Step step;

        private Late(HopShade after, Step step) {
            this.after = after;
            this.step = step;
        }
    }

    private final Consumer<HopNode> out;
    private final List<Late> owed;

    HopBrood(boolean defers, Consumer<HopNode> out) {
        this.out = out;
        this.owed = defers ? new ArrayList<Late>() : null;
    }

    boolean defers() {
        return owed != null;
    }

    void owes(HopShade after, Step step) {
        owed.add(new Late(after, step));
    }

    void grow(HopNode rest) {
        for (Late late : rest.later) {
            late.after.corners();
            late.step.grow(this);
        }
    }

    void accept(HopNode node) {
        out.accept(node);
    }

    HopNode rest(HopNode of) {
        if (owed == null || owed.isEmpty()) {
            return null;
        }
        owed.forEach(late -> late.after.rests());
        HopNode rest = new HopNode(of, HopNode.Kind.PRESS, of.y, of.vy, of.ground, of.pad, of.rung, of.shade);
        rest.later = owed;
        rest.late = of.late + HopTree.LATE;
        rest.far = of.far;
        rest.doubt = of.doubt;
        rest.score = of.score;
        rest.home = of.home;
        rest.loss = of.loss;
        return rest;
    }
}
