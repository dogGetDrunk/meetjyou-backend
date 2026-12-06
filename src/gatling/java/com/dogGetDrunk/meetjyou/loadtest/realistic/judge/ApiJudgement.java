package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

/**
 * @param failurePercent failures as a percentage of samples (0 when there are none)
 * @param severity       how far the worse of the two limits is exceeded, as a multiple of the limit
 *                       (p95 / 1000 ms or failure % / 1 %); used to rank breaching APIs
 */
public record ApiJudgement(
        String name,
        ApiState state,
        long samples,
        long failures,
        long expected,
        Long p95Millis,
        double failurePercent,
        double severity) {

    private static final double PERCENT = 100.0;

    static ApiJudgement of(ApiStats stats, ApiState state) {
        double failurePercent = stats.samples() == 0 ? 0 : stats.failures() * PERCENT / stats.samples();
        double latencyRatio = stats.p95Millis() == null
                ? 0
                : stats.p95Millis() / (double) StageJudge.P95_LIMIT_MILLIS;
        double failureRatio = failurePercent / StageJudge.FAILURE_LIMIT_PERCENT;
        return new ApiJudgement(
                stats.name(),
                state,
                stats.samples(),
                stats.failures(),
                stats.expected(),
                stats.p95Millis(),
                failurePercent,
                Math.max(latencyRatio, failureRatio));
    }
}
