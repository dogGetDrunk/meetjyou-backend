package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * Collects every request outcome of one stage run, shared by all virtual users.
 *
 * <p>Judgment uses only flows that started in the hold window, while the Gatling-KO count covers every
 * phase, because Gatling's own KO total (which it is compared with) does too.
 */
public final class Recorder {

    private static final double PERCENTILE_95 = 0.95;

    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> flowsStarted = new ConcurrentHashMap<>();
    private final Map<String, LongAdder> flowsFinished = new ConcurrentHashMap<>();
    private final AtomicLong gatlingKo = new AtomicLong();
    private final AtomicLong concurrentConflicts = new AtomicLong();

    /**
     * @param phase        phase the enclosing flow started in
     * @param latencyMillis null when no response arrived
     */
    public void record(String name, Phase phase, Outcome outcome, Long latencyMillis, String errorCode) {
        if (outcome.isGatlingKo()) {
            gatlingKo.incrementAndGet();
        }
        if (phase != Phase.HOLD) {
            return;
        }
        if (ExpectedOutcomes.CONCURRENT_REQUEST_CONFLICT.equals(errorCode)) {
            concurrentConflicts.incrementAndGet();
        }
        buckets.computeIfAbsent(name, key -> new Bucket()).add(outcome, latencyMillis);
    }

    public void flowStarted(String flow, Phase phase) {
        if (phase == Phase.HOLD) {
            flowsStarted.computeIfAbsent(flow, key -> new LongAdder()).increment();
        }
    }

    public void flowFinished(String flow, Phase phase) {
        if (phase == Phase.HOLD) {
            flowsFinished.computeIfAbsent(flow, key -> new LongAdder()).increment();
        }
    }

    public RecorderSnapshot snapshot() {
        List<ApiStats> apis = new ArrayList<>();
        new TreeMap<>(buckets).forEach((name, bucket) -> apis.add(bucket.toStats(name)));
        return new RecorderSnapshot(
                apis,
                sum(flowsStarted),
                sum(flowsFinished),
                gatlingKo.get(),
                concurrentConflicts.get());
    }

    /** Nearest-rank percentile: the smallest value with at least 95 % of the values at or below it. */
    static Long p95(long[] values) {
        if (values.length == 0) {
            return null;
        }
        long[] sorted = values.clone();
        Arrays.sort(sorted);
        int rank = (int) Math.ceil(PERCENTILE_95 * sorted.length);
        return sorted[rank - 1];
    }

    private static Map<String, Long> sum(Map<String, LongAdder> counters) {
        Map<String, Long> result = new TreeMap<>();
        counters.forEach((key, value) -> result.put(key, value.sum()));
        return result;
    }

    private static final class Bucket {
        private long samples;
        private long failures;
        private long expected;
        private final List<Long> latencies = new ArrayList<>();

        synchronized void add(Outcome outcome, Long latencyMillis) {
            samples++;
            if (outcome.isFailure()) {
                failures++;
            }
            if (outcome == Outcome.EXPECTED) {
                expected++;
            }
            if (latencyMillis != null) {
                latencies.add(latencyMillis);
            }
        }

        synchronized ApiStats toStats(String name) {
            long[] values = latencies.stream().mapToLong(Long::longValue).toArray();
            return new ApiStats(name, samples, failures, expected, p95(values));
        }
    }
}
