package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

/** Judgment of one request name in one stage. */
public enum ApiState {
    PASS(true),
    FAIL(true),
    INSUFFICIENT(false),
    NOT_RUN(false);

    private final boolean judged;

    ApiState(boolean judged) {
        this.judged = judged;
    }

    public boolean isJudged() {
        return judged;
    }
}
