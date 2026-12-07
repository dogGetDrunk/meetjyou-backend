package com.dogGetDrunk.meetjyou.loadtest.realistic;

import com.dogGetDrunk.meetjyou.loadtest.realistic.judge.RequestSpec;
import io.gatling.javaapi.core.ChainBuilder;
import io.gatling.javaapi.core.Session;

import java.util.List;
import java.util.function.Function;

import static io.gatling.javaapi.core.CoreDsl.StringBody;
import static io.gatling.javaapi.core.CoreDsl.doIf;
import static io.gatling.javaapi.core.CoreDsl.exec;
import static io.gatling.javaapi.http.HttpDsl.http;

/**
 * PAR (pre-authenticated download URL) requests. Each uuid costs the server one OCI Object Storage
 * call, so they go out only for sessions the budget chose and only while the run's budget lasts.
 */
final class Par {

    private static final int BATCH_MAX = 50;

    private Par() {
    }

    /** @param selector puts the uuids the app would ask for under {@link Keys#PAR_UUIDS} */
    static ChainBuilder batch(RequestSpec spec, String path, Function<Session, Session> selector) {
        return exec(selector::apply)
                .doIf(session -> chosen(session) && !uuids(session).isEmpty()
                        && LoadTestContext.get().parBudget().tryUse(uuids(session).size()))
                .then(Api.call(spec, http(spec.name()).post(Api.V1 + path)
                        .body(StringBody(session -> Json.uuidArray(uuids(session)))).asJson()));
    }

    static ChainBuilder single(RequestSpec spec, Function<Session, String> path) {
        return doIf(session -> chosen(session) && LoadTestContext.get().parBudget().tryUse(1))
                .then(Api.call(spec, http(spec.name()).post(path)));
    }

    private static boolean chosen(Session session) {
        return session.getBoolean(Keys.PAR);
    }

    private static List<String> uuids(Session session) {
        List<String> uuids = session.getList(Keys.PAR_UUIDS);
        return uuids.size() > BATCH_MAX ? uuids.subList(0, BATCH_MAX) : uuids;
    }
}
