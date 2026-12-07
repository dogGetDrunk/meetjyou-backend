package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

/**
 * Judges one finished stage: {@code StageReport <result json> <gatling console log>}.
 *
 * <p>Runs after Gatling exits because the KO cross-check needs Gatling's final console totals, which
 * the simulation itself cannot see. Writes the verdict into the result file, re-renders the
 * repetition summary and prints {@code VERDICT=<verdict>} for the stage runner.
 */
public final class StageReport {

    private static final int USAGE_ERROR = 2;

    private StageReport() {
    }

    public static void main(String[] args) throws IOException {
        if (args.length != 2 || args[0].isBlank() || args[1].isBlank()) {
            System.err.println("usage: StageReport <result json> <gatling console log>");
            System.exit(USAGE_ERROR);
        }
        Path resultFile = Path.of(args[0]);
        Path consoleLog = Path.of(args[1]);
        StageResult result = StageFiles.read(resultFile);
        List<String> lines = Files.exists(consoleLog) ? Files.readAllLines(consoleLog) : List.of();
        Long consoleKo = GatlingConsoleParser.lastKoTotal(lines);
        StageResult judged = result.judged(StageJudge.judge(result.toJudgeInput(consoleKo)), consoleKo);
        StageFiles.write(resultFile, judged);

        Path dir = resultFile.toAbsolutePath().getParent();
        List<StageResult> repetition = StageFiles.readRepetition(dir, judged.repetition());
        Files.writeString(StageFiles.summaryPath(dir, judged.repetition()),
                SummaryRenderer.render(judged.repetition(), repetition));
        System.out.println("VERDICT=" + judged.verdict() + " (" + judged.verdictReason() + ")");
    }
}
