package dev.slopium.visibility;

import java.util.ArrayList;
import java.util.List;
import java.util.NoSuchElementException;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class UpdateBankTest {
    private static final class Ticker implements net.minecraft.world.level.block.entity.TickingBlockEntity {
        public void tick() { throw new AssertionError("Unexpected call"); }
        public boolean isRemoved() { return false; }
        public net.minecraft.core.BlockPos getPos() { return net.minecraft.core.BlockPos.ZERO; }
        public String getType() { return "test"; }
    }

    @Test void indexOnlyBindsCurrentWrapperAndCancellationCannotCrossSlots() {
        var gate = new TickGate();
        var old = new Ticker();
        var replacement = new Ticker();
        try {
            var index = TickIndex.begin(2);
            gate.schedule(12,10,0,1,this);
            assertFalse(index.asleep(old));
            TickIndex.remember(replacement,gate,null,null);
            assertEquals(-1,gate.slot);
            TickIndex.remember(old,gate,null,null);
            assertEquals(0,gate.slot);
            assertTrue(index.matches(0,old));
            TickIndex.finish();
            index = TickIndex.begin(1);
            assertFalse(index.asleep(replacement));
            var other = new TickGate();
            other.schedule(13,10,0,1,this);
            TickIndex.remember(replacement,other,null,null);
            gate.cancelAppointment();
            assertEquals(0,other.slot);
            assertTrue(index.matches(0,replacement));
            other.wake(14,2);
            assertEquals(-1,other.slot);
            assertFalse(index.matches(0,replacement));
            TickIndex.finish();
            TickIndex.begin(0);
            TickIndex.finish();
        } finally { TickIndex.clear(); }
    }

    @Test void cursorForwardsVanillaRemovalInOrder() {
        var list=new ArrayList<>(List.of(0,1,2,3,4,5,6));
        var it=new TickCursor<>(list.iterator(),i->i%2==0);
        assertTrue(it.hasNext());
        assertTrue(it.hasNext());
        assertEquals(1,it.next());
        it.remove();
        assertThrows(IllegalStateException.class,it::remove);
        assertEquals(3,it.next());
        assertEquals(5,it.next());
        it.remove();
        assertFalse(it.hasNext());
        assertThrows(NoSuchElementException.class,it::next);
        assertEquals(List.of(0,2,3,4,6),list);
    }

    @Test void existingCadenceIsNeverSkipped() {
        var gate=new TickGate();
        for(int interval=2;interval<=20;interval++) for(int phase:new int[]{Integer.MIN_VALUE,-23,0,9,65535}) {
            long tick=127;
            gate.schedule(tick,interval,phase,0,null);
            assertFalse(gate.asleep(tick));
            assertFalse(gate.asleep(tick-1));
            for(long t=tick+1;t<=tick+interval;t++) {
                if((t+phase)%interval==0) { assertFalse(gate.asleep(t)); break; }
                assertTrue(gate.asleep(t));
            }
        }
    }

    @Test void packetOrRebindCancelsAppointment() {
        var gate=new TickGate();
        gate.schedule(11,10,0,2,this);
        assertTrue(gate.asleep(14));
        gate.wake(14,2);
        assertFalse(gate.asleep(14));
        assertNull(gate.state);
        gate.schedule(21,10,0,3,this);
        gate.cancelAppointment();
        assertFalse(gate.asleep(22));
    }

    @Test void distanceHasMonotoneBoundedPeriodAndStableSlots() {
        for(int max=2; max<=10;max++) {
            int prior=1;
            for(int d=0;d<=100;d++) {
                int n=VisualBudget.period(d*d,20,max);
                assertTrue(n>=prior && n<=max);
                if(d<=20) assertEquals(1,n);
                prior=n;
                int phase=VisualBudget.phase(-1024*d);
                int hits=0;
                for(int f=0;f<n*3;f++) if(VisualBudget.due(f,phase,n)) hits++;
                assertEquals(3,hits);
            }
        }
    }

    @Test void budgetCannotStarveDistantOrFirstUpdate() {
        var owner=new OwnedInstances(null);
        VisualBudget.begin(100);
        VisualBudget.finish(System.nanoTime()-1_000_000);
        assertTrue(VisualBudget.reserve(100,owner,10,50));
        VisualBudget.begin(110);
        VisualBudget.finish(System.nanoTime()-1_000_000);
        assertFalse(VisualBudget.reserve(110,owner,10,50));
        VisualBudget.begin(120);
        VisualBudget.finish(System.nanoTime()-1_000_000);
        assertTrue(VisualBudget.reserve(120,owner,10,50));
    }
}
