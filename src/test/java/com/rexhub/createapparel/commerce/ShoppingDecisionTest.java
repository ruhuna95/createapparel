package com.rexhub.createapparel.commerce;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ShoppingDecisionTest {
    @Test void inclusiveBoundariesAndSingleCandidateSuppression() {
        int[] prices = {1,10,11,25,26,50,51,75,76,100,101};
        double[] expected = {1,1,.8,.8,.5,.5,.25,.25,.1,.1,0};
        for (int i = 0; i < prices.length; i++)
            assertEquals(expected[i], ShoppingDecision.willingness(prices[i], 100));
        assertEquals(0, ShoppingDecision.willingness(1, 0));
        assertEquals(.1, ShoppingDecision.willingness(Long.MAX_VALUE, Long.MAX_VALUE));
        assertEquals(.5, ShoppingDecision.premium(40, 20, 1));
    }
}
