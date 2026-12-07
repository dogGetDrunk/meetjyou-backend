package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import org.junit.jupiter.api.Test;

import java.time.Duration;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MeasurementClockTest {

    private static final long START = 1_000_000;
    private final MeasurementClock clock = new MeasurementClock(START, Duration.ofSeconds(120), Duration.ofSeconds(180));

    @Test
    void warmupEndsAtTheFirstHoldInstant() {
        assertEquals(Phase.WARMUP, clock.phaseAt(START));
        assertEquals(Phase.WARMUP, clock.phaseAt(START + 119_999));
        assertEquals(Phase.HOLD, clock.phaseAt(START + 120_000));
    }

    @Test
    void holdEndsAtTheFirstTailInstant() {
        assertEquals(Phase.HOLD, clock.phaseAt(START + 299_999));
        assertEquals(Phase.TAIL, clock.phaseAt(START + 300_000));
    }
}
