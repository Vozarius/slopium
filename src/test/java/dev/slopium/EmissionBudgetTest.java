package dev.slopium;
import dev.slopium.visibility.EmissionBudget;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class EmissionBudgetTest {
    @Test void steadyOverloadSamplesAcrossTheStreamWithoutExceedingBudget() {
        var budget = new EmissionBudget();
        for (int i=0;i<64;i++) budget.allow(16);
        for (double offset : new double[]{0, .35, .9}) {
            budget.nextTick(offset);
            for (int group=0;group<16;group++) {
                int count=0;
                for (int i=0;i<4;i++) if (budget.allow(16)) count++;
                assertEquals(1,count);
            }
            assertTrue(budget.full(16));
        }
        budget.reset();
        assertTrue(budget.allow(1));
    }
    @Test void changingOffsetChangesWhichEmitterSurvives() {
        var budget = new EmissionBudget();
        for (int i=0;i<4;i++) budget.allow(1);
        budget.nextTick(0);
        assertFalse(budget.allow(1));
        for (int i=0;i<3;i++) budget.allow(1);
        budget.nextTick(.9);
        assertTrue(budget.allow(1));
        assertFalse(budget.allow(1));
    }

    @Test void distantDebrisCannotStarveNearbyEffects() {
        var budget = new EmissionBudget();
        for (int i=0;i<12;i++) {
            assertFalse(budget.reserveForNearby(48));
            assertTrue(budget.allow(48));
        }
        assertTrue(budget.reserveForNearby(48));
        for (int i=0;i<36;i++) assertTrue(budget.allow(48));
        assertTrue(budget.full(48));
        budget.reset();
        assertFalse(budget.reserveForNearby(1));
        assertTrue(budget.reserveForNearby(0));
    }
    @Test void boundedAndReset() {
        var budget = new EmissionBudget();
        assertTrue(budget.allow(2)); assertFalse(budget.full(2));
        assertTrue(budget.allow(2)); assertTrue(budget.full(2));
        assertFalse(budget.allow(2)); assertFalse(budget.allow(2));
        budget.reset(); assertTrue(budget.allow(2));
    }
    @Test void zeroAndChangedLimit() {
        var budget = new EmissionBudget();
        assertFalse(budget.allow(0)); assertFalse(budget.allow(-1));
        assertTrue(budget.allow(1)); assertFalse(budget.allow(1));
        assertTrue(budget.allow(2)); assertFalse(budget.allow(2));
    }
}
