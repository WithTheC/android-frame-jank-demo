package dev.fluency.jank;

import static org.junit.Assert.*;
import static dev.fluency.jank.FrameGapRule.Verdict.*;
import org.junit.Test;
import dev.fluency.jank.FrameGapRule.Decision;
import dev.fluency.jank.FrameGapRule.Tick;

public class FrameGapRuleTest {
    private final FrameGapRule rule = new FrameGapRule();
    private final Tick first = new Tick(1000, 300_000_000L);

    private Decision after(long ns) {
        return rule.evaluate(first, new Tick(1234, first.callbackNs + ns));
    }

    @Test public void firstFrameNeedsBaseline() {
        assertEquals(FIRST_FRAME, rule.evaluate(null, first).verdict);
        assertEquals(FIRST_FRAME, rule.evaluate(new Tick(0, 0L), first).verdict);
    }

    @Test public void thresholdsAreExclusiveBeforeRounding() {
        assertEquals(AT_OR_BELOW_MIN, after(16_000_000).verdict);
        assertEquals(AT_OR_BELOW_MIN, after(84_000_000).verdict);
        assertEquals(JANK, after(84_000_001).verdict);
        assertEquals(JANK, after(9_999_999_999L).verdict);
        assertEquals(AT_OR_ABOVE_MAX, after(10_000_000_000L).verdict);
        assertEquals(AT_OR_ABOVE_MAX, after(10_100_000_000L).verdict);
    }

    @Test public void callbackClockSurvivesWallClockJump() {
        Decision d = rule.evaluate(first, new Tick(12, first.callbackNs + 84_000_001L));
        assertEquals(JANK, d.verdict);
        assertEquals(FrameGapRule.Clock.CALLBACK_NS, d.clock);
        assertEquals(1084, d.endWallMs);
        assertEquals(AT_OR_BELOW_MIN, rule.evaluate(first, new Tick(999999, first.callbackNs)).verdict);
    }

    @Test public void missingOrBackwardsEndpointUsesWallClock() {
        for (Tick start : new Tick[]{first, new Tick(1000, null)}) {
            for (Long endNs : new Long[]{null, 123L}) {
                Decision d = rule.evaluate(start, new Tick(1085, endNs));
                assertEquals(FrameGapRule.Clock.WALL_MS, d.clock);
                assertEquals(85, d.interval);
                assertEquals(JANK, d.verdict);
            }
        }
        assertEquals(AT_OR_BELOW_MIN, rule.evaluate(first, new Tick(1084, null)).verdict);
        assertEquals(AT_OR_ABOVE_MAX, rule.evaluate(first, new Tick(11000, null)).verdict);
    }

    @Test public void configurableLowerBound() {
        FrameGapRule custom = new FrameGapRule(200);
        assertEquals(AT_OR_BELOW_MIN, custom.evaluate(first, new Tick(1200, 500_000_000L)).verdict);
        assertEquals(JANK, custom.evaluate(first, new Tick(1200, 500_000_001L)).verdict);
        for (long invalid : new long[]{0, 10000}) {
            assertThrows(IllegalArgumentException.class, () -> new FrameGapRule(invalid));
        }
    }
}
