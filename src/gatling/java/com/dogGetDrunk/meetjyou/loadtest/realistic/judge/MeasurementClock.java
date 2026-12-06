package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.time.Duration;

/**
 * Splits one stage run into warmup, hold and tail by the time since the run started.
 *
 * <p>Only flows that start inside the hold window are judged: under constant session arrivals the
 * number of concurrent sessions keeps rising until one full session length has passed, so warmup
 * must be at least the session cap, and flows started after the hold run against a draining load.
 */
public final class MeasurementClock {

    private final long startMillis;
    private final long holdStartMillis;
    private final long holdEndMillis;

    public MeasurementClock(long startMillis, Duration warmup, Duration hold) {
        this.startMillis = startMillis;
        this.holdStartMillis = startMillis + warmup.toMillis();
        this.holdEndMillis = holdStartMillis + hold.toMillis();
    }

    /** Warmup end is the first hold instant and hold end is the first tail instant. */
    public Phase phaseAt(long nowMillis) {
        if (nowMillis < holdStartMillis) {
            return Phase.WARMUP;
        }
        if (nowMillis < holdEndMillis) {
            return Phase.HOLD;
        }
        return Phase.TAIL;
    }

    public long elapsedMillis(long nowMillis) {
        return nowMillis - startMillis;
    }
}
