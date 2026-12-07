package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.Comparator;
import java.util.List;
import java.util.Map;

/**
 * Renders one repetition's stages as markdown: a stage table, then per stage an API table and the
 * actual flow mix. The mix is what the run really did (hold-window flows started), which can differ
 * from the model's ratios when flows end early or the PAR session count is fixed per stage.
 */
public final class SummaryRenderer {

    private static final String NONE = "-";
    private static final double PERCENT = 100.0;

    private SummaryRenderer() {
    }

    public static String render(String repetition, List<StageResult> stages) {
        List<StageResult> sorted = stages.stream().sorted(Comparator.comparingDouble(StageResult::rate)).toList();
        StringBuilder out = new StringBuilder();
        out.append("# Load test repetition ").append(repetition).append("\n\n");
        appendStageTable(out, sorted);
        sorted.forEach(stage -> appendStageDetail(out, stage));
        return out.toString();
    }

    private static void appendStageTable(StringBuilder out, List<StageResult> stages) {
        out.append("| stage | sessions/s | flows/s | rps | verdict | reason | breaching APIs | PAR used/skipped |\n");
        out.append("|---|---|---|---|---|---|---|---|\n");
        for (StageResult stage : stages) {
            out.append("| %s | %s | %.2f | %.2f | %s | %s | %s | %d/%d |\n".formatted(
                    stage.label(),
                    formatRate(stage.rate()),
                    stage.flowsPerSec(),
                    stage.requestsPerSec(),
                    stage.verdict() == null ? "not judged" : stage.verdict(),
                    stage.verdictReason() == null ? NONE : stage.verdictReason(),
                    stage.breaching() == null || stage.breaching().isEmpty() ? NONE : String.join(", ", stage.breaching()),
                    stage.parCallsUsed(),
                    stage.parCallsSkipped()));
        }
        out.append('\n');
    }

    private static void appendStageDetail(StringBuilder out, StageResult stage) {
        out.append("## Stage ").append(stage.label()).append("\n\n");
        out.append("| API | samples | p95 ms | failure % | expected | state |\n");
        out.append("|---|---|---|---|---|---|\n");
        List<ApiJudgement> rows = stage.judgements() == null ? List.of() : stage.judgements();
        for (ApiJudgement api : rows) {
            out.append("| %s | %d | %s | %.2f | %d | %s |\n".formatted(
                    api.name(),
                    api.samples(),
                    api.p95Millis() == null ? NONE : api.p95Millis().toString(),
                    api.failurePercent(),
                    api.expected(),
                    api.state()));
        }
        out.append('\n');
        appendMix(out, stage.flowsStarted(), stage.flowsFinished());
    }

    private static void appendMix(StringBuilder out, Map<String, Long> started, Map<String, Long> finished) {
        long total = started.values().stream().mapToLong(Long::longValue).sum();
        out.append("| flow | started | finished | share % |\n");
        out.append("|---|---|---|---|\n");
        started.forEach((flow, count) -> out.append("| %s | %d | %d | %.1f |\n".formatted(
                flow,
                count,
                finished.getOrDefault(flow, 0L),
                total == 0 ? 0.0 : count * PERCENT / total)));
        out.append('\n');
    }

    private static String formatRate(double rate) {
        return rate == Math.rint(rate) ? Long.toString((long) rate) : Double.toString(rate);
    }
}
