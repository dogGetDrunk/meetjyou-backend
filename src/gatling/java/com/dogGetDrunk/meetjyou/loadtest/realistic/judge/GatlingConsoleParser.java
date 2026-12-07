package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Reads Gatling's KO total from the console output of a run.
 *
 * <p>Gatling prints the global statistics block several times during a run and once more at the end,
 * so the last "request count" line is the final one. Older versions print {@code (OK=x KO=y)}, newer
 * ones a {@code | total | OK | KO} table row (KO shown as {@code -} when zero); both are accepted.
 */
public final class GatlingConsoleParser {

    private static final Pattern REQUEST_COUNT = Pattern.compile("(?i)^>\\s*request count\\b(.*)$");
    private static final Pattern KO_ASSIGNMENT = Pattern.compile("KO=\\s*(\\d+)");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    // Cells after splitting the rest of the line on "|": [label padding, total, OK, KO].
    private static final int KO_COLUMN = 3;
    private static final String NO_VALUE = "-";
    private static final String THOUSANDS_SEPARATOR = ",";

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
        // Table form: "| total | OK | KO"; the KO cell is "-" when no request failed.
        String[] cells = rest.split("\\|");
        if (cells.length <= KO_COLUMN) {
            return null;
        }
        // Gatling groups digits ("2,506"), so the separator goes before the number check.
        String ko = cells[KO_COLUMN].strip().replace(THOUSANDS_SEPARATOR, "");
        if (NO_VALUE.equals(ko)) {
            return 0L;
        }
        return NUMBER.matcher(ko).matches() ? Long.parseLong(ko) : null;
    }
}
