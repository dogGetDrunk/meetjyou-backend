package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

/**
 * How one request ended.
 *
 * <p>{@link #NO_RESPONSE} and {@link #REJECTED} are exactly the cases Gatling itself marks KO, because
 * every request validates its status against an allowed set; the runner compares their count with
 * Gatling's KO total to catch requests the recorder never saw. {@link #UNEXPECTED_CODE} is an allowed
 * status carrying an error code we do not accept (a 409 that is not a known race): a failure for the
 * judgment, but Gatling counts it OK.
 */
public enum Outcome {
    OK(false, false),
    EXPECTED(false, false),
    UNEXPECTED_CODE(true, false),
    REJECTED(true, true),
    NO_RESPONSE(true, true);

    private final boolean failure;
    private final boolean gatlingKo;

    Outcome(boolean failure, boolean gatlingKo) {
        this.failure = failure;
        this.gatlingKo = gatlingKo;
    }

    public boolean isFailure() {
        return failure;
    }

    public boolean isGatlingKo() {
        return gatlingKo;
    }
}
