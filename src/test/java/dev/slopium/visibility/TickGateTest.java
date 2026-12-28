package dev.slopium.visibility;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TickGateTest {
    @Test void cadenceMatchesFloorModForSignedPositionHashes() {
        var gate = new TickGate();
        for (long tick : new long[]{0, 1, 299, Long.MAX_VALUE})
            for (int period = 2; period <= 20; period++)
                for (int phase : new int[]{Integer.MIN_VALUE, -301, -1, 0, 1, 301, Integer.MAX_VALUE})
                    assertEquals(Math.floorMod(tick + phase, period) != 0,
                        gate.skip(tick, true, 0, period, phase));
    }

    @Test void newCityBandsRespectWakeAndKeepOldProfilesUnchanged() {
        assertEquals(5, TickGate.cityInterval(575,20));
        assertEquals(10, TickGate.cityInterval(576,20));
        assertEquals(10, TickGate.cityInterval(2303,20));
        assertEquals(20, TickGate.cityInterval(2304,20));
        assertEquals(11, TickGate.cityInterval(2304,11));
        assertEquals(20, TickGate.grace(true,10,20));
        assertEquals(20, TickGate.grace(false,20,20));
        int grace = TickGate.grace(true,20,20);
        assertEquals(2,grace);
        var gate = new TickGate();
        gate.wake(10,grace);
        for(int i=10;i<14;i++) assertFalse(gate.skip(i,true,grace,20,0));
        assertTrue(gate.skip(14,true,grace,20,0));
        assertFalse(gate.skip(20,true,grace,20,0));
    }

    @Test void cityBandsRespectConfiguredMaximumAndSpreadWork() {
        assertEquals(3, TickGate.cityInterval(575, 10));
        assertEquals(6, TickGate.cityInterval(576, 10));
        assertEquals(6, TickGate.cityInterval(2303, 10));
        assertEquals(10, TickGate.cityInterval(2304, 10));
        assertEquals(2, TickGate.cityInterval(600, 2));
        for (int period : new int[]{3,6,10}) {
            int due = 0;
            for (int phase = 0; phase < 60; phase++)
                if (!new TickGate().skip(50, true, 0, period, phase)) due++;
            assertEquals(60 / period, due);
        }
    }

    @Test void resetHiddenRestartsGraceAndPreservesPacketWake() {
        var gate = new TickGate();
        gate.skip(0, true, 20, 4, 0);
        assertTrue(gate.skip(21, true, 20, 4, 0));
        gate.resetHidden();
        assertFalse(gate.skip(22, true, 20, 4, 0));
        assertFalse(gate.skip(40, true, 20, 4, 0));
        gate.wake(50, 100);
        gate.resetHidden();
        assertFalse(gate.skip(99, true, 20, 4, 0));
        assertFalse(gate.skip(149, true, 20, 4, 0));
    }
    @Test void grantsInitialGraceAndStaggersHiddenTicks() {
        var gate = new TickGate();
        for (int t = 0; t < 20; t++) assertFalse(gate.skip(t, true, 20, 4, 0));
        int skipped = 0;
        for (int t = 20; t < 40; t++) if (gate.skip(t, true, 20, 4, 0)) skipped++;
        assertEquals(15, skipped);
    }

    @Test void becomingVisibleImmediatelyRestoresFullRateAndResetsGrace() {
        var gate = new TickGate();
        gate.skip(0, true, 20, 4, 0);
        assertTrue(gate.skip(21, true, 20, 4, 0));
        assertFalse(gate.skip(22, false, 20, 4, 0));
        assertFalse(gate.skip(23, true, 20, 4, 0));
        assertFalse(gate.skip(40, true, 20, 4, 0));
    }

    @Test void packetsForceWakeAndServerTimeResetDoesNotFreezeObject() {
        var gate = new TickGate();
        gate.skip(0, true, 20, 4, 0);
        gate.wake(25, 20);
        for (int t = 25; t < 45; t++) assertFalse(gate.skip(t, true, 20, 4, 0));
        assertFalse(gate.skip(0, true, 20, 4, 0));
    }
}
