package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

/**
 * Stage verdict. The stage runner continues after PASS and INSUFFICIENT and stops after FAIL and
 * INVALID: a stage with too few samples says nothing about the limit, while an invalid one (no free
 * account, KO mismatch, aborted run) means the next stage would be measured the same broken way.
 */
public enum Verdict {
    PASS(true),
    INSUFFICIENT(true),
    FAIL(false),
    INVALID(false);

    private final boolean continues;

    Verdict(boolean continues) {
        this.continues = continues;
    }

    public boolean continues() {
        return continues;
    }
}
