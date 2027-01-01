package dev.slopium.visibility;

import java.util.BitSet;

/** A set bit can skip a *previously checked* compact entry only until its due tick.
 * A stale timeout can only wake early. Cancellations take effect during iteration. */
final class WakeQueue {
    private final BitSet sleeping=new BitSet();
    private final BitSet[] wake=new BitSet[32];

    WakeQueue() {
        for(int i=0;i<wake.length;i++) wake[i]=new BitSet();
    }
    void reset() {
        sleeping.clear();
        for(var mask:wake) mask.clear();
    }
    void sleep(int i,long now,long due) {
        if(due<=now || due-now>=32) return;
        sleeping.set(i);
        wake[(int)due&31].set(i);
    }
    void advance(long now) {
        var due=wake[(int)now&31];
        sleeping.andNot(due);
        due.clear();
    }
    void cancel(int i) { sleeping.clear(i); }
    int next(int i) { return sleeping.nextClearBit(i); }
}
