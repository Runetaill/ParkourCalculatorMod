package de.legoshi.parkourcalc.core.route.far;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

public class StepRoomTest {

    private static final long SECOND = 1_000_000_000L;
    private static final double USED = 0.72;

    @Test
    public void oneLongCleaningEveryTenSecondsKeepsTheThreadsAtWork() {
        StepRoom room = StepRoom.at(4, 0L);
        long cleaned = 0L;
        for (int second = 1; second <= 60; second++) {
            cleaned += second % 10 == 0 ? 900L : 20L;
            assertEquals("after " + second + " s", 4, room.looks(second * SECOND, USED, cleaned));
        }
    }

    @Test
    public void cleaningAllTheTimeSendsThreadsHomeWithinThreeSeconds() {
        StepRoom room = StepRoom.at(16, 0L);
        int crew = 16;
        for (int second = 1; second <= 3; second++) {
            crew = room.looks(second * SECOND, 0.9, 950L * second);
        }
        assertTrue(crew + " threads", crew <= 4);
    }

    @Test
    public void cleaningForAThirdOfTheTimeSendsThreadsHomeStepByStep() {
        StepRoom room = StepRoom.at(16, 0L);
        int crew = 16;
        for (int second = 1; second <= 30; second++) {
            crew = room.looks(second * SECOND, USED, 350L * second);
        }
        assertTrue(crew + " threads", crew > 4 && crew < 16);
    }

    @Test
    public void theThreadsComeBackOnceThereIsLittleToClean() {
        StepRoom room = StepRoom.at(4, 0L);
        for (int second = 1; second <= 3; second++) {
            room.looks(second * SECOND, 0.9, 950L * second);
        }
        int crew = 0;
        for (int second = 4; second <= 8; second++) {
            crew = room.looks(second * SECOND, USED, 2850L);
        }
        assertEquals(4, crew);
    }
}
