package dev.slopium.visibility;

/** The delay classes are individually ordered by the render frame.
 * Merge just their heads. A visual is linked in at most one queue. */
final class RecheckQueue<T extends RecheckQueue.Node<T>> {
    enum Delay {
        NEW(0), RETRY(1), HIDDEN(8), VISIBLE(20), OWNED(8);
        final int frames;
        Delay(int frames) { this.frames=frames; }
    }
    static class Node<T> {
        T prev, following;
        int lane=-1;
        long due, order;
    }
    private static class Lane<T> { T head, tail; }
    private final java.util.List<Lane<T>> lanes=java.util.List.of(new Lane<>(),new Lane<>(),new Lane<>(),new Lane<>(),new Lane<>());
    private long sequence;

    void add(T entry, long frame, Delay delay) {
        if(entry.lane!=-1) throw new IllegalStateException("Already scheduled");
        entry.lane=delay.ordinal();
        entry.due=frame+delay.frames;
        entry.order=sequence++;
        var q=lanes.get(entry.lane);
        entry.prev=q.tail;
        if(q.tail!=null) q.tail.following=entry;
        else q.head=entry;
        q.tail=entry;
    }

    void remove(T entry) {
        if(entry.lane<0) return;
        var q=lanes.get(entry.lane);
        if(entry.prev==null) q.head=entry.following;
        else entry.prev.following=entry.following;
        if(entry.following==null) q.tail=entry.prev;
        else entry.following.prev=entry.prev;
        entry.prev=entry.following=null;
        entry.lane=-1;
    }

    T ready(long frame) { return ready(frame,frame,frame); }

    // Separate lanes avoid head-of-line blocking. Untracked handles need
    // regular refresh for replacement/recycling even at a fixed camera.
    T ready(long frame, long visibleThrough, long ownedThrough) {
        T best=null;
        for(int i=0;i<lanes.size();i++) {
            T e=lanes.get(i).head;
            long limit=i==Delay.VISIBLE.ordinal() ? visibleThrough :
                i==Delay.OWNED.ordinal() ? ownedThrough : frame;
            if(e!=null && e.due<=limit && (best==null || e.due<best.due ||
                    (e.due==best.due && e.order<best.order))) best=e;
        }
        return best;
    }

    void clear() {
        for(var q:lanes) while(q.head!=null) remove(q.head);
    }
}
