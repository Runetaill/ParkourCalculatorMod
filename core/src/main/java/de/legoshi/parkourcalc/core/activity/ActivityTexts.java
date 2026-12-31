package de.legoshi.parkourcalc.core.activity;

import de.legoshi.parkourcalc.core.NoTurnSearchController;
import de.legoshi.parkourcalc.core.anglesolver.AngleSolverState;
import de.legoshi.parkourcalc.core.anglesolver.SolveResult;
import de.legoshi.parkourcalc.core.route.RouteSpan;
import de.legoshi.parkourcalc.core.ui.Settings;

import java.util.Locale;

public final class ActivityTexts {

    private static final int MOST_MISSED = 6;

    private ActivityTexts() {
    }

    public static String solve(AngleSolverState state) {
        return "started, T" + (state.getStartTick() + 1) + " to T" + (state.getLandingTick() + 1) + ", " + state.getEffort()
                + (state.getEffort() == AngleSolverState.Effort.FAST ? "" : ", budget " + state.getBudgetMs() + " ms") + ", goal "
                + (state.isCustomAngle() ? state.getCustomAngleDeg() + " deg" : state.getAxis() + " " + state.getGoal())
                + ", inputs " + state.getDefaultInputs() + ", sprint " + state.getDefaultSprint();
    }

    public static String solved(SolveResult result) {
        if (result == null) return "cancelled, no result";
        StringBuilder text = new StringBuilder(result.headline()).append(", ").append(result.getMet()).append('/').append(result.getTotal()).append(" constraints met");
        if (result.getSolver() != null) text.append(", by ").append(result.getSolver());
        for (SolveResult.Detail detail : result.getDetails()) text.append(", ").append(detail.label).append(' ').append(detail.value);
        int missed = 0;
        for (SolveResult.Outcome outcome : result.getOutcomes()) {
            if (outcome.met || missed++ >= MOST_MISSED) continue;
            text.append("\nmissed ").append(outcome.field).append(' ').append(outcome.relation).append(" at ").append(outcome.tick)
                    .append(", found ").append(outcome.found).append(", margin ").append(outcome.margin);
        }
        if (result.getNotice() != null) text.append("\nnotice: ").append(result.getNoticeLabel() == null ? "" : result.getNoticeLabel() + ". ").append(result.getNotice());
        return text.toString();
    }

    public static String route(RouteSpan span, Settings settings) {
        return span.running() + " started, from T" + (span.start() + 1) + (span.isRange() ? " to T" + (span.end() + 1) : " to the goal")
                + ", clicks " + (settings.routeButtons ? "allowed" : "none")
                + String.format(Locale.ROOT, ", budget %.1f s", span.budgetMs() / 1000.0);
    }

    public static String strats(NoTurnSearchController search) {
        String outcome = search.outcome();
        return search.results().size() + " Strats" + (outcome == null ? "" : ", " + outcome);
    }
}
