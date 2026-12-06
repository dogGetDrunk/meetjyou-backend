package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StageJudgeTest {

    private static final long FAST = 200;

    private static ApiStats api(String name, long samples, long failures, Long p95) {
        return new ApiStats(name, samples, failures, 0, p95);
    }

    private static JudgeInput input(List<ApiStats> apis) {
        return new JudgeInput(apis, List.of(), 0, 0, 0L, false);
    }

    private static List<ApiStats> withTwoHealthy(ApiStats subject) {
        return List.of(subject, api("b", 100, 0, FAST), api("c", 100, 0, FAST));
    }

    @Test
    void sampleCountBelowMinimumIsShownButNotJudged() {
        assertEquals(ApiState.INSUFFICIENT, StageJudge.judgeApi(api("a", 49, 49, 5000L)).state());
        assertEquals(ApiState.FAIL, StageJudge.judgeApi(api("a", 50, 49, 5000L)).state());
        assertEquals(ApiState.PASS, StageJudge.judgeApi(api("a", 50, 0, FAST)).state());
    }

    @Test
    void failureRateOfExactlyOnePercentPasses() {
        assertEquals(ApiState.PASS, StageJudge.judgeApi(api("a", 100, 1, FAST)).state());
        assertEquals(ApiState.FAIL, StageJudge.judgeApi(api("a", 100, 2, FAST)).state());
        // 1 of 99 is 1.01 %: above the limit even though the count is the same as the passing case.
        assertEquals(ApiState.FAIL, StageJudge.judgeApi(api("a", 99, 1, FAST)).state());
    }

    @Test
    void p95OfExactlyOneSecondPasses() {
        assertEquals(ApiState.PASS, StageJudge.judgeApi(api("a", 100, 0, 1000L)).state());
        assertEquals(ApiState.FAIL, StageJudge.judgeApi(api("a", 100, 0, 1001L)).state());
    }

    @Test
    void apiWithoutLatencyIsJudgedByFailuresOnly() {
        // Every request timed out: no latency, but 100 % failures.
        assertEquals(ApiState.FAIL, StageJudge.judgeApi(api("a", 60, 60, null)).state());
    }

    @Test
    void expectedNameWithoutSamplesIsShownAsNotRun() {
        JudgeInput input = new JudgeInput(withTwoHealthy(api("a", 100, 0, FAST)),
                List.of("a", "b", "c", "STOMP CONNECT"), 0, 0, 0L, false);

        StageJudgement judgement = StageJudge.judge(input);

        ApiJudgement missing = judgement.apis().stream()
                .filter(api -> api.name().equals("STOMP CONNECT")).findFirst().orElseThrow();
        assertEquals(ApiState.NOT_RUN, missing.state());
        assertEquals(Verdict.PASS, judgement.verdict());
    }

    @Test
    void stagePassesWhenEveryJudgedApiIsWithinLimits() {
        StageJudgement judgement = StageJudge.judge(input(withTwoHealthy(api("a", 100, 1, 1000L))));

        assertEquals(Verdict.PASS, judgement.verdict());
    }

    @Test
    void stageFailsAndRanksBreachingApisByDistanceOverTheLimit() {
        List<ApiStats> apis = List.of(
                api("slow", 100, 0, 1500L),
                api("failing", 100, 5, FAST),
                api("ok", 100, 0, FAST));

        StageJudgement judgement = StageJudge.judge(input(apis));

        assertEquals(Verdict.FAIL, judgement.verdict());
        assertEquals(List.of("failing", "slow"), judgement.breaching().stream().map(ApiJudgement::name).toList());
    }

    @Test
    void stageWithFewerThanThreeJudgedApisIsInsufficient() {
        List<ApiStats> apis = List.of(api("a", 100, 0, FAST), api("b", 100, 0, FAST), api("c", 10, 0, FAST));

        assertEquals(Verdict.INSUFFICIENT, StageJudge.judge(input(apis)).verdict());
    }

    @Test
    void failingApiDecidesEvenWhenFewApisWereJudged() {
        List<ApiStats> apis = List.of(api("a", 100, 0, 3000L));

        assertEquals(Verdict.FAIL, StageJudge.judge(input(apis)).verdict());
    }

    @Test
    void invalidConditionsComeBeforeFail() {
        List<ApiStats> failing = withTwoHealthy(api("a", 100, 50, 3000L));

        assertEquals(Verdict.INVALID, StageJudge.judge(new JudgeInput(failing, List.of(), 1, 0, 0L, false)).verdict());
        assertEquals(Verdict.INVALID, StageJudge.judge(new JudgeInput(failing, List.of(), 0, 0, 0L, true)).verdict());
    }

    @Test
    void koMismatchWithGatlingMakesTheStageInvalid() {
        List<ApiStats> healthy = withTwoHealthy(api("a", 100, 0, FAST));

        assertEquals(Verdict.PASS, StageJudge.judge(new JudgeInput(healthy, List.of(), 0, 7, 7L, false)).verdict());
        assertEquals(Verdict.INVALID, StageJudge.judge(new JudgeInput(healthy, List.of(), 0, 7, 8L, false)).verdict());
        assertEquals(Verdict.INVALID, StageJudge.judge(new JudgeInput(healthy, List.of(), 0, 7, null, false)).verdict());
    }
}
