package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.List;
import java.util.Map;

/**
 * One stage's result file. The simulation writes the measurements; {@link StageReport} adds the
 * judgment fields afterwards, once Gatling's console KO total is known.
 *
 * @param rate          injected session arrivals per second
 * @param flowsPerSec   hold-window flows that ran to their end, per second of hold
 * @param requestsPerSec hold-window recorded requests per second of hold
 * @param serverCommit  commit of the server under test (deployed image in production)
 * @param toolCommit    commit of the checkout that ran the load generator
 */
public record StageResult(
        String label,
        String repetition,
        double rate,
        long warmupSec,
        long holdSec,
        long sessionCapSec,
        String startedAt,
        double flowsPerSec,
        double requestsPerSec,
        Map<String, Long> flowsStarted,
        Map<String, Long> flowsFinished,
        List<ApiStats> apis,
        List<String> expectedNames,
        long accountStarved,
        long recorderKo,
        long concurrentConflicts,
        long parSessions,
        long parCallsUsed,
        long parCallsSkipped,
        String serverCommit,
        String toolCommit,
        boolean aborted,
        Verdict verdict,
        String verdictReason,
        Long gatlingKo,
        List<ApiJudgement> judgements,
        List<String> breaching) {

    public JudgeInput toJudgeInput(Long consoleKo) {
        return new JudgeInput(apis, expectedNames, accountStarved, recorderKo, consoleKo, aborted);
    }

    public StageResult judged(StageJudgement judgement, Long consoleKo) {
        List<String> breachingNames = judgement.breaching().stream().map(ApiJudgement::name).toList();
        return new StageResult(label, repetition, rate, warmupSec, holdSec, sessionCapSec, startedAt,
                flowsPerSec, requestsPerSec, flowsStarted, flowsFinished, apis, expectedNames,
                accountStarved, recorderKo, concurrentConflicts, parSessions, parCallsUsed,
                parCallsSkipped, serverCommit, toolCommit, aborted, judgement.verdict(),
                judgement.reason(), consoleKo, judgement.apis(), breachingNames);
    }
}
