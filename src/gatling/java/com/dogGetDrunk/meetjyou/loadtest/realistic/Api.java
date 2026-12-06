package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.RequestSpec;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.Account;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget;
import com.dogGetDrunk.meetjyou.loadtest.realistic.model.FakeTarget.Kind;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.Session;
import io.gatling.javaapi.http.HttpRequestActionBuilder;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;

import static io.gatling.javaapi.core.CoreDsl.bodyString;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.core.CoreDsl.pause;
import static io.gatling.javaapi.core.CoreDsl.regex;
import static io.gatling.javaapi.core.CoreDsl.responseTimeInMillis;
import static io.gatling.javaapi.http.HttpDsl.status;

/**
 * Builds the scenario's HTTP calls so that every one is captured the same way.
 *
 * <p>Each request first saves its status, response time and error code into the session, then
 * validates the status against the request's allowed set, so Gatling marks KO exactly the
 * no-response and rejected-status cases the recorder counts. The step after the request hands the
 * saved values to the recorder; a missing status there means no response arrived.
 */
final class Api {

    static final String V1 = "/api/v1";
    private static final String AUTHORIZATION = "Authorization";
    private static final String ERROR_CODE_PATTERN = "\"errorCode\"\\s*:\\s*\"([A-Z_]+)\"";
    private static final int SUCCESS_MIN = 200;
    private static final int SUCCESS_MAX = 299;

    private Api() {
    }

    static ChainBuilder call(RequestSpec spec, HttpRequestActionBuilder request) {
        return build(spec, request, false);
    }

    /** Same as {@link #call} and keeps the response body under {@link Keys#BODY} for the next step. */
    static ChainBuilder callWithBody(RequestSpec spec, HttpRequestActionBuilder request) {
        return build(spec, request, true);
    }

    /**
     * The lounge's first page as the app loads it: up to three attempts (0.5 s and 1 s apart) and,
     * when an answer takes longer than 2.5 s, one more identical request. The app fires that hedge in
     * parallel while the first is still pending; here it follows the slow answer (assumption in the
     * behavior model document).
     */
    static ChainBuilder retriedAndHedged(ChainBuilder call) {
        return exec(call)
                .doIf(Api::lastFailed).then(pause(BehaviorModel.FIRST_RETRY_DELAY).exec(call)
                        .doIf(Api::lastFailed).then(pause(BehaviorModel.SECOND_RETRY_DELAY).exec(call)))
                .doIf(session -> !lastFailed(session)
                        && session.getLong(Keys.LAST_LATENCY) > BehaviorModel.HEDGE_AFTER_MILLIS)
                .then(exec(call));
    }

    /** A path whose uuid must come from the fake-data guard, never from a raw response field. */
    static Function<Session, String> path(String template, String key, Kind kind) {
        return session -> V1 + template.formatted(((FakeTarget) session.get(key)).uuidOf(kind));
    }

    static boolean lastFailed(Session session) {
        return session.getBoolean(Keys.LAST_FAILED);
    }

    static Account account(Session session) {
        return session.get(Keys.ACCOUNT);
    }

    static boolean has(Session session, String key) {
        return session.contains(key);
    }

    private static ChainBuilder build(RequestSpec spec, HttpRequestActionBuilder request, boolean keepBody) {
        HttpRequestActionBuilder captured = request
                .header(AUTHORIZATION, session -> "Bearer " + account(session).accessToken())
                .check(
                        status().saveAs(Keys.STATUS),
                        responseTimeInMillis().saveAs(Keys.LATENCY),
                        regex(ERROR_CODE_PATTERN).optional().saveAs(Keys.ERROR_CODE));
        if (keepBody) {
            captured = captured.check(bodyString().saveAs(Keys.BODY));
        }
        captured = captured.check(status().in(allowedStatuses(spec)));
        return exec(session -> session.remove(Keys.BODY))
                .exec(captured)
                .exec(session -> LoadTestContext.get().capture(spec, session));
    }

    private static List<Integer> allowedStatuses(RequestSpec spec) {
        List<Integer> statuses = new ArrayList<>();
        for (int status = SUCCESS_MIN; status <= SUCCESS_MAX; status++) {
            statuses.add(status);
        }
        statuses.addAll(spec.expected().keySet());
        return statuses;
    }
}
