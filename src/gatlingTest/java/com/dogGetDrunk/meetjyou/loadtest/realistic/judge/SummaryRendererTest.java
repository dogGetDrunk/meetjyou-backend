package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Path;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SummaryRendererTest {

    private static StageResult stage(String label, double rate, long p95) {
        StageResult measured = new StageResult(label, "R1", rate, 120, 180, 120, "2026-12-07T00:00:00Z",
                1.5, 12.0, Map.of("browse", 9L, "chat", 1L), Map.of("browse", 9L, "chat", 1L),
                List.of(new ApiStats("GET posts", 100, 0, 0, p95), new ApiStats("GET me", 100, 0, 0, 10L),
                        new ApiStats("GET alerts", 100, 0, 0, 10L)),
                List.of("GET posts", "GET me", "GET alerts", "STOMP CONNECT"), 0, 0, 0, 30, 450, 0,
                "server", "tool", false, null, null, null, null, null);
        return measured.judged(StageJudge.judge(measured.toJudgeInput(0L)), 0L);
    }

    @Test
    void rendersStageTableThenApiAndMixTablesInRateOrder() {
        String markdown = SummaryRenderer.render("R1", List.of(stage("R1-4", 4, 1500), stage("R1-2", 2, 300)));

        assertTrue(markdown.indexOf("| R1-2 |") < markdown.indexOf("| R1-4 |"));
        assertTrue(markdown.contains("| R1-2 | 2 | 1.50 | 12.00 | PASS |"));
        assertTrue(markdown.contains("| R1-4 | 4 | 1.50 | 12.00 | FAIL | limit exceeded | GET posts | 450/0 |"));
        assertTrue(markdown.contains("| GET posts | 100 | 1500 | 0.00 | 0 | FAIL |"));
        assertTrue(markdown.contains("| STOMP CONNECT | 0 | - | 0.00 | 0 | NOT_RUN |"));
        assertTrue(markdown.contains("| browse | 9 | 9 | 90.0 |"));
    }

    @Test
    void resultFileRoundTripsWithItsJudgement(@TempDir Path dir) {
        StageResult judged = stage("R1-2", 2, 300);

        StageFiles.write(StageFiles.resultPath(dir, judged.label()), judged);

        List<StageResult> read = StageFiles.readRepetition(dir, "R1");
        assertEquals(1, read.size());
        assertEquals(Verdict.PASS, read.get(0).verdict());
        assertEquals(judged.apis(), read.get(0).apis());
        assertEquals(List.of(), StageFiles.readRepetition(dir, "R2"));
    }
}
