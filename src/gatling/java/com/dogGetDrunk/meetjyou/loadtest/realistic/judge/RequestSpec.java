package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.Map;
import java.util.Set;

/**
 * One request name of the scenario and the non-2xx responses it accepts.
 *
 * @param name     the request name used in Gatling stats, the result file and the judgment
 * @param expected status code to the error codes accepted with it; empty for most reads
 */
public record RequestSpec(String name, Map<Integer, Set<String>> expected) {

    private static final int SUCCESS_MIN = 200;
    private static final int SUCCESS_MAX = 299;

    public RequestSpec {
        expected = Map.copyOf(expected);
    }

    public static RequestSpec of(String name) {
        return new RequestSpec(name, Map.of());
    }

    public static RequestSpec withExpected(String name, int status, Set<String> codes) {
        return new RequestSpec(name, Map.of(status, codes));
    }

    /** Statuses Gatling validates against: any 2xx plus the statuses of the expected outcomes. */
    public boolean isAllowedStatus(int status) {
        return isSuccess(status) || expected.containsKey(status);
    }

    public Outcome classify(Integer status, String errorCode) {
        if (status == null) {
            return Outcome.NO_RESPONSE;
        }
        if (isSuccess(status)) {
            return Outcome.OK;
        }
        Set<String> codes = expected.get(status);
        if (codes == null) {
            return Outcome.REJECTED;
        }
        return codes.contains(errorCode) ? Outcome.EXPECTED : Outcome.UNEXPECTED_CODE;
    }

    private static boolean isSuccess(int status) {
        return status >= SUCCESS_MIN && status <= SUCCESS_MAX;
    }
}
