package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Judges one stage by the measurement protocol: an API breaks when its hold-window p95 is above one
 * second or more than 1 % of its responses fail; a stage holds when no judged API breaks.
 *
 * <p>Both limits are inclusive (p95 of exactly 1000 ms and exactly 1.0 % failures pass), and an API
 * with fewer than {@link #MIN_SAMPLES} responses is shown but not judged, so a handful of slow
 * requests in a rarely used flow cannot decide the stage.
 */
public final class StageJudge {

    public static final int MIN_SAMPLES = 50;
    public static final long P95_LIMIT_MILLIS = 1000;
    public static final long FAILURE_LIMIT_PERCENT = 1;
    public static final int MIN_JUDGED_APIS = 3;
    private static final long PERCENT = 100;

    private StageJudge() {
    }

    public static StageJudgement judge(JudgeInput input) {
        List<ApiJudgement> apis = judgeApis(input);
        List<ApiJudgement> breaching = apis.stream()
                .filter(api -> api.state() == ApiState.FAIL)
                .sorted(Comparator.comparingDouble(ApiJudgement::severity).reversed())
                .toList();
        long judged = apis.stream().filter(api -> api.state().isJudged()).count();
        String invalidReason = resolveInvalidReason(input);
        if (invalidReason != null) {
            return new StageJudgement(Verdict.INVALID, invalidReason, apis, breaching);
        }
        if (!breaching.isEmpty()) {
            return new StageJudgement(Verdict.FAIL, "limit exceeded", apis, breaching);
        }
        if (judged < MIN_JUDGED_APIS) {
            String reason = "only %d APIs reached %d samples".formatted(judged, MIN_SAMPLES);
            return new StageJudgement(Verdict.INSUFFICIENT, reason, apis, breaching);
        }
        return new StageJudgement(Verdict.PASS, "all judged APIs within limits", apis, breaching);
    }

    static ApiJudgement judgeApi(ApiStats stats) {
        if (stats.samples() == 0) {
            return ApiJudgement.of(stats, ApiState.NOT_RUN);
        }
        if (stats.samples() < MIN_SAMPLES) {
            return ApiJudgement.of(stats, ApiState.INSUFFICIENT);
        }
        boolean failureBreach = stats.failures() * PERCENT > stats.samples() * FAILURE_LIMIT_PERCENT;
        boolean latencyBreach = stats.p95Millis() != null && stats.p95Millis() > P95_LIMIT_MILLIS;
        return ApiJudgement.of(stats, failureBreach || latencyBreach ? ApiState.FAIL : ApiState.PASS);
    }

    private static List<ApiJudgement> judgeApis(JudgeInput input) {
        Map<String, ApiStats> byName = new LinkedHashMap<>();
        input.expectedNames().forEach(name -> byName.put(name, new ApiStats(name, 0, 0, 0, null)));
        input.apis().forEach(stats -> byName.put(stats.name(), stats));
        List<ApiJudgement> result = new ArrayList<>();
        byName.values().forEach(stats -> result.add(judgeApi(stats)));
        return result;
    }

    private static String resolveInvalidReason(JudgeInput input) {
        if (input.aborted()) {
            return "run aborted";
        }
        if (input.accountStarved() > 0) {
            return "%d sessions found no free account".formatted(input.accountStarved());
        }
        if (input.gatlingKo() == null) {
            return "Gatling KO total not found in the console log";
        }
        if (input.gatlingKo() != input.recorderKo()) {
            return "Gatling KO %d != recorded %d".formatted(input.gatlingKo(), input.recorderKo());
        }
        return null;
    }
}
