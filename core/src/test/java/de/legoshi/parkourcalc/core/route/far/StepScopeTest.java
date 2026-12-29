package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepScopeTest {

    @Test
    public void onlyShortWaysLeaveDetoursOutOfTheMap() {
        for (StepScope scope = StepScope.FIRST; scope.wider() != null; scope = scope.wider()) {
            assertTrue(scope.spare(200.0) <= 200.0);
            assertEquals(Double.POSITIVE_INFINITY, scope.spare(2800.0), 0.0);
        }
    }
}
