package com.dogGetDrunk.meetjyou.loadtest.realistic.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ParBudgetTest {

    @Test
    void onlyTheFirstHoldSessionsAreChosen() {
        ParBudget budget = new ParBudget(1000, 2);

        assertFalse(budget.selectSession(false));
        assertTrue(budget.selectSession(true));
        assertTrue(budget.selectSession(true));
        assertFalse(budget.selectSession(true));
        assertEquals(2, budget.sessions());
    }

    @Test
    void negativeLimitChoosesEverySessionIncludingWarmup() {
        ParBudget budget = new ParBudget(1000, -1);

        assertTrue(budget.selectSession(false));
        assertTrue(budget.selectSession(true));
    }

    @Test
    void callsThatDoNotFitAreSkippedAndCounted() {
        ParBudget budget = new ParBudget(10, -1);

        assertTrue(budget.tryUse(10));
        assertFalse(budget.tryUse(1));
        assertEquals(10, budget.used());
        assertEquals(1, budget.skipped());
    }
}
