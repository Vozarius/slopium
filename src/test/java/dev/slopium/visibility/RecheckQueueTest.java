package dev.slopium.visibility;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class RecheckQueueTest {
    static final class Item extends RecheckQueue.Node<Item> {}
    @Test void parkedVisibleLaneDoesNotBlockRevealsNewOwnersOrRetries() {
        var queue=new RecheckQueue<Item>();
        var visible=new Item(); var hidden=new Item(); var retry=new Item(); var fresh=new Item();
        var owned=new Item();
        queue.add(owned,14,RecheckQueue.Delay.OWNED);
        queue.add(visible,1,RecheckQueue.Delay.VISIBLE);
        queue.add(hidden,20,RecheckQueue.Delay.HIDDEN);
        queue.add(retry,30,RecheckQueue.Delay.RETRY);
        queue.add(fresh,0,RecheckQueue.Delay.NEW);
        for(var expected:List.of(fresh,hidden,retry)) {
            assertSame(expected,queue.ready(40,20,20));
            queue.remove(expected);
        }
        assertNull(queue.ready(40,20,20));
        assertSame(owned,queue.ready(40,20,40));
        assertSame(visible,queue.ready(40,40,20));
    }
    @Test void matchesSortedQueueThroughBacklogsAndRemoval() {
        var queue=new RecheckQueue<Item>();
        var sorted=new TreeSet<>(Comparator.comparingLong((Item i)->i.due).thenComparingLong(i->i.order));
        var random=new Random(33);
        var delays=RecheckQueue.Delay.values();
        for(int frame=1;frame<=200;frame++) {
            for(int j=0;j<20;j++) {
                Item item=new Item();
                var delay=delays[random.nextInt(delays.length)];
                queue.add(item,delay==RecheckQueue.Delay.NEW?0:frame,delay);
                sorted.add(item);
            }
            if(frame%4==0) queue.remove(sorted.pollLast());
            for(int j=0;j<18;j++) {
                Item expected=sorted.isEmpty() || sorted.first().due>frame ? null : sorted.first();
                assertSame(expected,queue.ready(frame));
                if(expected==null) break;
                sorted.remove(expected); queue.remove(expected);
                if(j==0) {
                    queue.add(expected,frame,RecheckQueue.Delay.RETRY);
                    sorted.add(expected);
                }
            }
        }
        queue.clear();
        assertNull(queue.ready(Long.MAX_VALUE));
        for(var item:sorted) assertEquals(-1,item.lane);
    }
}
