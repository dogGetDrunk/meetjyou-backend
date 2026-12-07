package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.MeasurementClock;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.Outcome;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.Phase;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.Recorder;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.RecorderSnapshot;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.RequestSpec;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.StageFiles;
import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.StageResult;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.Account;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.AccountPool;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeDataGuard;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FixtureManifest;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.ParBudget;
import io.gatling.javaapi.core.Session;

import java.time.Instant;
import java.util.HashSet;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

/**
 * State shared by every virtual user of one stage run: the account pool, the fake-data guard, the
 * PAR budget, the measurement clock and the recorder. The simulation creates it once.
 */
final class LoadTestContext {

    private static volatile LoadTestContext current;

    private static final double MILLIS_PER_SECOND = 1000.0;

    private final LoadTestConfig config;
    private final AccountPool pool;
    private final FakeDataGuard guard;
    private final FixtureManifest fixture;
    private final ParBudget parBudget;
    private final Recorder recorder = new Recorder();
    private final LongAdder releasedSessions = new LongAdder();
    private final LongAdder sessionsPastCap = new LongAdder();
    private final AtomicLong longestHoldMillis = new AtomicLong();
    private volatile MeasurementClock clock;
    private volatile Instant startedAt;

    LoadTestContext(LoadTestConfig config, List<Account> accounts, FakeDataGuard guard, FixtureManifest fixture) {
        this.config = config;
        this.pool = new AccountPool(accounts);
        this.guard = guard;
        this.fixture = fixture;
        this.parBudget = new ParBudget(config.parBudget(), config.parSessions());
    }

    static void install(LoadTestContext context) {
        current = context;
    }

    static LoadTestContext get() {
        return current;
    }

    /** Called right before injection starts, so warmup is measured from the first arrival. */
    void startClock() {
        startedAt = Instant.now();
        clock = new MeasurementClock(startedAt.toEpochMilli(), config.warmup(), config.hold());
    }

    Phase phaseNow() {
        return clock.phaseAt(System.currentTimeMillis());
    }

    FakeDataGuard guard() {
        return guard;
    }

    FixtureManifest fixture() {
        return fixture;
    }

    ParBudget parBudget() {
        return parBudget;
    }

    Session startSession(Session session) {
        return pool.take()
                .map(account -> session
                        .set(Keys.ACCOUNT, account)
                        .set(Keys.SESSION_START, System.currentTimeMillis())
                        .set(Keys.PAR, parBudget.selectSession(phaseNow() == Phase.HOLD))
                        .set(Keys.THUMB_CACHE, new HashSet<String>())
                        .set(Keys.PROFILE_CACHE, new HashSet<String>())
                        .set(Keys.LIST_ITEMS, List.of())
                        .set(Keys.LIST_PAGE, 0))
                .orElseGet(() -> session.set(Keys.NO_ACCOUNT, true));
    }

    Session endSession(Session session) {
        if (session.contains(Keys.ACCOUNT)) {
            pool.release(session.get(Keys.ACCOUNT));
            trackHold(System.currentTimeMillis() - session.getLong(Keys.SESSION_START));
        }
        return session.remove(Keys.ACCOUNT);
    }

    /**
     * How long sessions held their account. The pool formula assumes an account comes back at
     * about the session cap, so the stage log shows how far sessions actually ran past it.
     */
    private void trackHold(long heldMillis) {
        releasedSessions.increment();
        longestHoldMillis.accumulateAndGet(heldMillis, Math::max);
        if (heldMillis > config.sessionCap().toMillis()) {
            sessionsPastCap.increment();
        }
    }

    boolean withinCap(Session session) {
        long started = session.getLong(Keys.SESSION_START);
        return System.currentTimeMillis() - started < config.sessionCap().toMillis();
    }

    Session startFlow(Session session, String flow) {
        Phase phase = phaseNow();
        recorder.flowStarted(flow, phase);
        return session.set(Keys.FLOW_NAME, flow).set(Keys.FLOW_PHASE, phase).set(Keys.FLOW_FAILED, false);
    }

    /** A flow counts as finished (for flows/s) only when none of its requests failed. */
    Session endFlow(Session session) {
        if (!session.getBoolean(Keys.FLOW_FAILED)) {
            recorder.flowFinished(session.getString(Keys.FLOW_NAME), session.get(Keys.FLOW_PHASE));
        }
        return session;
    }

    /** Hands what the request's checks saved to the recorder; see {@link Api#call}. */
    Session capture(RequestSpec spec, Session session) {
        Integer status = session.contains(Keys.STATUS) ? session.getInt(Keys.STATUS) : null;
        Long latency = status != null && session.contains(Keys.LATENCY) ? session.getLong(Keys.LATENCY) : null;
        String errorCode = session.contains(Keys.ERROR_CODE) ? session.getString(Keys.ERROR_CODE) : null;
        return record(spec, session.remove(Keys.STATUS).remove(Keys.LATENCY).remove(Keys.ERROR_CODE),
                spec.classify(status, errorCode), latency, errorCode);
    }

    Session record(RequestSpec spec, Session session, Outcome outcome, Long latency, String errorCode) {
        recorder.record(spec.name(), session.get(Keys.FLOW_PHASE), outcome, latency, errorCode);
        Session next = session.set(Keys.LAST_FAILED, outcome.isFailure())
                .set(Keys.LAST_LATENCY, latency == null ? 0L : latency);
        return outcome.isFailure() ? next.set(Keys.FLOW_FAILED, true) : next;
    }

    void writeResult(boolean aborted) {
        RecorderSnapshot snapshot = recorder.snapshot();
        double holdSec = config.hold().toSeconds();
        long finished = snapshot.flowsFinished().values().stream().mapToLong(Long::longValue).sum();
        long requests = snapshot.apis().stream().mapToLong(api -> api.samples()).sum();
        StageResult result = new StageResult(config.stageLabel(), config.repetition(), config.rate(),
                config.warmup().toSeconds(), config.hold().toSeconds(), config.sessionCap().toSeconds(),
                String.valueOf(startedAt), finished / holdSec, requests / holdSec,
                snapshot.flowsStarted(), snapshot.flowsFinished(), snapshot.apis(), Catalog.names(),
                pool.starved(), snapshot.gatlingKo(), snapshot.concurrentConflicts(), parBudget.sessions(),
                parBudget.used(), parBudget.skipped(), config.serverCommit(), config.toolCommit(), aborted,
                null, null, null, null, null);
        StageFiles.write(StageFiles.resultPath(config.resultDir(), config.stageLabel()), result);
        System.out.printf("Account hold: %d sessions, %d past the %ds cap, longest %.1fs%n",
                releasedSessions.sum(), sessionsPastCap.sum(), config.sessionCap().toSeconds(),
                longestHoldMillis.get() / MILLIS_PER_SECOND);
    }
}
