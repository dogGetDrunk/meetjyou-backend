package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.List;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Gatling's KO total from the console output of a run.
 *
 * <p>Gatling prints the global statistics block several times during a run and once more at the end,
 * so the last "request count" line is the final one. Older versions print {@code (OK=x KO=y)}, newer
 * ones a {@code | total | OK | KO} table row; both are accepted.
 */
public final class GatlingConsoleParser {

    private static final Pattern REQUEST_COUNT = Pattern.compile("(?i)^>\\s*request count\\b(.*)$");
    private static final Pattern KO_ASSIGNMENT = Pattern.compile("KO=\\s*(\\d+)");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final int TABLE_COLUMNS = 3;

    private GatlingConsoleParser() {
    }

    /** @return the final KO total, or null when no request count line is found */
    public static Long lastKoTotal(List<String> lines) {
        Long result = null;
        for (String line : lines) {
            Matcher matcher = REQUEST_COUNT.matcher(line.strip());
            if (matcher.matches()) {
                Long ko = parseKo(matcher.group(1));
                if (ko != null) {
                    result = ko;
                }
            }
        }
        return result;
    }

    private static Long parseKo(String rest) {
        Matcher assignment = KO_ASSIGNMENT.matcher(rest);
        if (assignment.find()) {
            return Long.parseLong(assignment.group(1));
        }
        List<String> numbers = NUMBER.matcher(rest).results().map(MatchResult::group).toList();
        if (numbers.size() < TABLE_COLUMNS) {
            return null;
        }
        return Long.parseLong(numbers.get(TABLE_COLUMNS - 1));
    }
}
