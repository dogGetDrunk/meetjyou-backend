package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.List;

/**
 * @param expectedNames every request name the scenario can issue; one without samples is shown as
 *                      not run instead of silently missing from the table
 * @param recorderKo    the recorder's count of Gatling-KO outcomes over every phase
 * @param gatlingKo     Gatling's own KO total from the console log, null when it could not be read
 * @param aborted       the run ended early (setup guard, crash), so its numbers mean nothing
 */
public record JudgeInput(
        List<ApiStats> apis,
        List<String> expectedNames,
        long accountStarved,
        long recorderKo,
        Long gatlingKo,
        boolean aborted) {
}
