package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.List;

/** @param breaching failing APIs, the one furthest over its limit first */
public record StageJudgement(
        Verdict verdict,
        String reason,
        List<ApiJudgement> apis,
        List<ApiJudgement> breaching) {
}
