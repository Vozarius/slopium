package dev.slopium.visibility;

import java.util.Iterator;
import java.util.NoSuchElementException;
import java.util.function.Predicate;

/**
 * Adapter for Level.tickBlockEntities' hasNext/next/immediate-remove loop only.
 * Never remove an entry on behalf of the bank. Forward removed tickers so that
 * vanilla performs exactly the same cleanup, in original order.
 */
public final class TickCursor<T> implements Iterator<T> {
    private final Iterator<T> source;
    private final Predicate<T> asleep;
    private T next;
    private boolean removable;

    public TickCursor(Iterator<T> source, Predicate<T> asleep) {
        this.source=source;
        this.asleep=asleep;
    }
    public boolean hasNext() {
        if(next!=null) return true;
        removable=false;
        while(source.hasNext()) {
            T candidate=source.next();
            if(asleep.test(candidate)) continue;
            next=candidate;
            return true;
        }
        return false;
    }
    public T next() {
        if(!hasNext()) throw new NoSuchElementException();
        T value=next;
        next=null;
        removable=true;
        return value;
    }
    public void remove() {
        if(!removable) throw new IllegalStateException();
        source.remove();
        removable=false;
    }
}
