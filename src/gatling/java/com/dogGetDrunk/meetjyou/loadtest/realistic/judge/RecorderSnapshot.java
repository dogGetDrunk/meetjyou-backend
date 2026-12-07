package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.List;
import java.util.Map;

/**
 * What a stage run measured, before judgment.
 *
 * @param flowsStarted        hold-window flows by flow name
 * @param flowsFinished       of those, the ones that ran to their end (flows/s counts these)
 * @param gatlingKo           no-response and rejected-status outcomes over every phase
 * @param concurrentConflicts hold-window lock-conflict 409s, also counted as failures
 */
public record RecorderSnapshot(
        List<ApiStats> apis,
        Map<String, Long> flowsStarted,
        Map<String, Long> flowsFinished,
        long gatlingKo,
        long concurrentConflicts) {
}
