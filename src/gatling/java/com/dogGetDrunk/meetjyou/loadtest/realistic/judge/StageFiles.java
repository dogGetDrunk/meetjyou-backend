package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** Reads and writes stage result files ({@code <stage label>.json}) in one result folder. */
public final class StageFiles {

    private static final String JSON_SUFFIX = ".json";
    private static final ObjectMapper MAPPER = new ObjectMapper().enable(SerializationFeature.INDENT_OUTPUT);

    private StageFiles() {
    }

    public static Path resultPath(Path dir, String label) {
        return dir.resolve(label + JSON_SUFFIX);
    }

    public static Path summaryPath(Path dir, String repetition) {
        return dir.resolve("summary-" + repetition + ".md");
    }

    public static void write(Path file, StageResult result) {
        try {
            Files.createDirectories(file.toAbsolutePath().getParent());
            MAPPER.writeValue(file.toFile(), result);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    public static StageResult read(Path file) {
        try {
            return MAPPER.readValue(file.toFile(), StageResult.class);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    /** Every stage result of one repetition in the folder. */
    public static List<StageResult> readRepetition(Path dir, String repetition) {
        List<StageResult> results = new ArrayList<>();
        try (Stream<Path> files = Files.list(dir)) {
            files.filter(file -> file.getFileName().toString().endsWith(JSON_SUFFIX))
                    .map(StageFiles::read)
                    .filter(result -> repetition.equals(result.repetition()))
                    .forEach(results::add);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        return results;
    }
}
