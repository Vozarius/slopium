package dev.slopium.visibility;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class WakeQueueTest {
    @Test void dueCancelAndResetRestoreOrderAcrossWords() {
        var q=new WakeQueue();
        for(int i=0;i<180;i++) q.sleep(i,31,34);
        assertEquals(180,q.next(0));
        q.cancel(67);
        assertEquals(67,q.next(0));
        assertEquals(180,q.next(68));
        q.advance(32);
        q.advance(33);
        assertEquals(67,q.next(0));
        q.advance(34);
        assertEquals(0,q.next(0));
        q.sleep(0,35,38);
        q.reset();
        assertEquals(0,q.next(0));
    }
    @Test void sublistsAndReplacementsInvalidateSlots() {
        var a=new TickerList<Integer>();
        a.add(1);
        int n=a.changes();
        a.set(0,3);
        assertEquals(1,a.replacements());
        a.remove(0);
        assertNotEquals(n,a.changes());
        a.subList(0,0);
        assertFalse(a.tracked());
    }
}
