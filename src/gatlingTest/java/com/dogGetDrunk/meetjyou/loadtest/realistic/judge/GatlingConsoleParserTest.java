package com.dogGetDrunk.meetjyou.loadtest.realistic.judge;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GatlingConsoleParserTest {

    @Test
    void readsTheLastKoTotalOfTheOlderFormat() {
        List<String> lines = List.of(
                "> request count                                         10 (OK=10     KO=0     )",
                "> request count                                       1234 (OK=1200   KO=34    )");

        assertEquals(34L, GatlingConsoleParser.lastKoTotal(lines));
    }

    @Test
    void readsTheTableFormat() {
        List<String> lines = List.of(
                "---- Global Information --------------------------------------|---Total---|-----OK----|----KO----",
                "> Request count                                                |      1234 |      1200 |        34");

        assertEquals(34L, GatlingConsoleParser.lastKoTotal(lines));
    }

    @Test
    void tableNumbersWithThousandsSeparatorsAreRead() {
        // Gatling 3.15 groups digits with commas; a stage with 1,000+ failures printed this line
        // and the KO total was reported as missing, turning a FAIL into an INVALID stage.
        List<String> lines = List.of(
                "> request count                                                                      |    13,488 |    10,982 |     2,506");

        assertEquals(2506L, GatlingConsoleParser.lastKoTotal(lines));
    }

    @Test
    void tableDashMeansNoKo() {
        // Gatling 3.15 prints "-" instead of 0 in the KO column when no request failed.
        List<String> lines = List.of(
                "> request count                                               |       432 |       432 |         -");

        assertEquals(0L, GatlingConsoleParser.lastKoTotal(lines));
    }

    @Test
    void missingLineGivesNull() {
        assertNull(GatlingConsoleParser.lastKoTotal(List.of("Simulation finished")));
    }
}
