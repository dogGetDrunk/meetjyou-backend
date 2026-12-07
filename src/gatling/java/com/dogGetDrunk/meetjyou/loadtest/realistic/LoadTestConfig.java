package com.dogGetDrunk.meetjyou.loadtest.realistic;

import java.nio.file.Path;
import java.time.Duration;
import java.util.Optional;

/**
 * Settings of one stage run, read from {@code -D} system properties (see the measurement protocol
 * document for what each one means and its production value).
 */
public record LoadTestConfig(
        String baseUrl,
        Path accountFile,
        Path fixtureFile,
        Optional<Path> fakeAuthorsFile,
        double rate,
        Duration warmup,
        Duration hold,
        Duration sessionCap,
        long parSessions,
        long parBudget,
        String repetition,
        String stageLabel,
        Path resultDir,
        TokenMode tokenMode,
        String serverCommit,
        String toolCommit) {

    /** {@code file}: tokens are used as issued (production). {@code dev}: refreshed by the local dev API. */
    public enum TokenMode {
        FILE,
        DEV,
    }

    private static final String DEFAULT_BASE_URL = "http://localhost:8080";
    private static final long DEFAULT_WARMUP_SEC = 120;
    private static final long DEFAULT_HOLD_SEC = 180;
    private static final long DEFAULT_SESSION_CAP_SEC = 120;
    private static final long DEFAULT_PAR_SESSIONS = 30;
    private static final long DEFAULT_PAR_BUDGET = 600;
    private static final String UNKNOWN = "unknown";

    public static LoadTestConfig fromSystemProperties() {
        double rate = Double.parseDouble(required("RATE"));
        String repetition = System.getProperty("REPETITION", "R0");
        LoadTestConfig config = new LoadTestConfig(
                System.getProperty("BASE_URL", DEFAULT_BASE_URL),
                Path.of(required("ACCOUNT_FILE")),
                Path.of(required("FIXTURE_FILE")),
                Optional.ofNullable(System.getProperty("FAKE_AUTHORS_FILE")).map(Path::of),
                rate,
                Duration.ofSeconds(Long.getLong("WARMUP_SEC", DEFAULT_WARMUP_SEC)),
                Duration.ofSeconds(Long.getLong("HOLD_SEC", DEFAULT_HOLD_SEC)),
                Duration.ofSeconds(Long.getLong("SESSION_CAP_SEC", DEFAULT_SESSION_CAP_SEC)),
                Long.getLong("PAR_SESSIONS", DEFAULT_PAR_SESSIONS),
                Long.getLong("PAR_BUDGET", DEFAULT_PAR_BUDGET),
                repetition,
                System.getProperty("STAGE_LABEL", repetition + "-" + rate),
                Path.of(System.getProperty("RESULT_DIR", "build/loadtest-results")),
                TokenMode.valueOf(System.getProperty("TOKEN_MODE", "file").toUpperCase()),
                System.getProperty("SERVER_COMMIT", UNKNOWN),
                System.getProperty("TOOL_COMMIT", UNKNOWN));
        config.validate();
        return config;
    }

    /** Sessions started late in warmup must have ended before hold starts, or hold opens on a rising load. */
    void validate() {
        if (warmup.compareTo(sessionCap) < 0) {
            throw new IllegalStateException("WARMUP_SEC (%d) must be at least SESSION_CAP_SEC (%d)"
                    .formatted(warmup.toSeconds(), sessionCap.toSeconds()));
        }
        if (rate <= 0) {
            throw new IllegalStateException("RATE must be positive");
        }
    }

    public String wsBaseUrl() {
        return baseUrl.replaceFirst("^http", "ws");
    }

    static String required(String name) {
        String value = System.getProperty(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("-D" + name + " is required");
        }
        return value;
    }
}
