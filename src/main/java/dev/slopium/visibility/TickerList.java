package dev.slopium.visibility;

import java.util.ArrayList;
import java.util.List;

/** Only the client Level's vanilla list. Structural changes update modCount.
 * ArrayList.set and subList.set would otherwise silently invalidate slot identities. */
public final class TickerList<T> extends ArrayList<T> {
    private long replacements;
    private boolean exposed;

    @Override public T set(int index,T element) {
        replacements++;
        return super.set(index,element);
    }
    @Override public List<T> subList(int from,int to) {
        exposed=true;
        return super.subList(from,to);
    }
    public boolean tracked() { return !exposed; }
    int changes() { return modCount; }
    long replacements() { return replacements; }
}
