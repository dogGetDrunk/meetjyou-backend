package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import java.util.concurrent.atomic.AtomicLong;

/**
 * Limits how many OCI pre-authenticated requests one run may create.
 *
 * <p>Every uuid in a PAR batch costs one Object Storage API call on the server (no existence check),
 * and the account's free tier is 50,000 calls a month shared by every run. Sessions are chosen for
 * PAR up front (the first N that start in the hold window, or all when N is negative); once the
 * budget is spent, later PAR requests are skipped and counted instead of failing the stage.
 */
public final class ParBudget {

    private final long budget;
    private final long sessionLimit;
    private final AtomicLong used = new AtomicLong();
    private final AtomicLong skipped = new AtomicLong();
    private final AtomicLong sessions = new AtomicLong();

    public ParBudget(long budget, long sessionLimit) {
        this.budget = budget;
        this.sessionLimit = sessionLimit;
    }

    /** Whether a session starting now sends PAR requests at all. */
    public boolean selectSession(boolean startsInHold) {
        if (sessionLimit < 0) {
            sessions.incrementAndGet();
            return true;
        }
        if (!startsInHold) {
            return false;
        }
        long previous = sessions.getAndUpdate(count -> count < sessionLimit ? count + 1 : count);
        return previous < sessionLimit;
    }

    /** Reserves {@code calls} OCI calls; false (and counted as skipped) when they do not fit. */
    public boolean tryUse(long calls) {
        long previous = used.getAndUpdate(current -> current + calls <= budget ? current + calls : current);
        boolean fits = previous + calls <= budget;
        if (!fits) {
            skipped.addAndGet(calls);
        }
        return fits;
    }

    public long used() {
        return used.get();
    }

    public long skipped() {
        return skipped.get();
    }

    public long sessions() {
        return sessions.get();
    }
}
