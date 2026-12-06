package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class RecorderTest {

    private static final RequestSpec APPLY = RequestSpec.withExpected(
            "POST apply", ExpectedOutcomes.CONFLICT, ExpectedOutcomes.APPLY_CONFLICT_CODES);
    private static final RequestSpec READ = RequestSpec.of("GET posts");

    private static ApiStats only(Recorder recorder) {
        return recorder.snapshot().apis().get(0);
    }

    @Test
    void classifiesByStatusAndErrorCode() {
        assertEquals(Outcome.OK, APPLY.classify(201, null));
        assertEquals(Outcome.EXPECTED, APPLY.classify(409, "PARTY_FULL"));
        assertEquals(Outcome.UNEXPECTED_CODE, APPLY.classify(409, ExpectedOutcomes.CONCURRENT_REQUEST_CONFLICT));
        assertEquals(Outcome.REJECTED, APPLY.classify(500, null));
        assertEquals(Outcome.REJECTED, READ.classify(409, "PARTY_FULL"));
        assertEquals(Outcome.NO_RESPONSE, READ.classify(null, null));
    }

    @Test
    void allowedStatusesAreSuccessAndExpectedOnes() {
        assertEquals(true, APPLY.isAllowedStatus(409));
        assertEquals(false, READ.isAllowedStatus(409));
        assertEquals(true, READ.isAllowedStatus(204));
    }

    @Test
    void expectedResponseIsNotAFailureButUnexpectedCodeIs() {
        Recorder recorder = new Recorder();
        recorder.record(APPLY.name(), Phase.HOLD, Outcome.EXPECTED, 30L, "PARTY_FULL");
        recorder.record(APPLY.name(), Phase.HOLD, Outcome.UNEXPECTED_CODE, 30L,
                ExpectedOutcomes.CONCURRENT_REQUEST_CONFLICT);

        ApiStats stats = only(recorder);

        assertEquals(2, stats.samples());
        assertEquals(1, stats.failures());
        assertEquals(1, stats.expected());
        assertEquals(1, recorder.snapshot().concurrentConflicts());
        // A 409 Gatling accepted is not a Gatling KO.
        assertEquals(0, recorder.snapshot().gatlingKo());
    }

    @Test
    void missingResponseIsAFailureWithoutLatency() {
        Recorder recorder = new Recorder();
        recorder.record(READ.name(), Phase.HOLD, Outcome.NO_RESPONSE, null, null);

        ApiStats stats = only(recorder);

        assertEquals(1, stats.samples());
        assertEquals(1, stats.failures());
        assertNull(stats.p95Millis());
        assertEquals(1, recorder.snapshot().gatlingKo());
    }

    @Test
    void failedStompConnectIsRecordedUnderItsName() {
        Recorder recorder = new Recorder();
        recorder.record("STOMP CONNECT", Phase.HOLD, Outcome.REJECTED, 40L, null);

        assertEquals("STOMP CONNECT", only(recorder).name());
        assertEquals(1, only(recorder).failures());
    }

    @Test
    void warmupAndTailAreLeftOutOfJudgmentButCountTowardGatlingKo() {
        Recorder recorder = new Recorder();
        recorder.record(READ.name(), Phase.WARMUP, Outcome.REJECTED, 10L, null);
        recorder.record(READ.name(), Phase.TAIL, Outcome.NO_RESPONSE, null, null);
        recorder.record(READ.name(), Phase.HOLD, Outcome.OK, 10L, null);
        recorder.flowStarted("browse", Phase.WARMUP);
        recorder.flowStarted("browse", Phase.HOLD);
        recorder.flowFinished("browse", Phase.HOLD);

        RecorderSnapshot snapshot = recorder.snapshot();

        assertEquals(1, snapshot.apis().get(0).samples());
        assertEquals(0, snapshot.apis().get(0).failures());
        assertEquals(2, snapshot.gatlingKo());
        assertEquals(Map.of("browse", 1L), snapshot.flowsStarted());
        assertEquals(Map.of("browse", 1L), snapshot.flowsFinished());
    }

    @Test
    void p95IsNearestRank() {
        long[] hundred = new long[100];
        for (int i = 0; i < hundred.length; i++) {
            hundred[i] = i + 1;
        }
        assertEquals(95L, Recorder.p95(hundred));
        assertEquals(7L, Recorder.p95(new long[] {7}));
        assertEquals(20L, Recorder.p95(new long[] {20, 10}));
        assertNull(Recorder.p95(new long[0]));
    }

    @Test
    void expectedCodesAreOnlyAcceptedWithTheirStatus() {
        RequestSpec approve = new RequestSpec("POST approve", Map.of(
                ExpectedOutcomes.NOT_FOUND, ExpectedOutcomes.APPROVE_NOT_FOUND_CODES,
                ExpectedOutcomes.CONFLICT, Set.of("PARTY_FULL")));

        assertEquals(Outcome.EXPECTED, approve.classify(404, "PARTY_JOIN_REQUEST_NOT_FOUND"));
        assertEquals(Outcome.UNEXPECTED_CODE, approve.classify(409, "PARTY_JOIN_REQUEST_NOT_FOUND"));
    }
}
