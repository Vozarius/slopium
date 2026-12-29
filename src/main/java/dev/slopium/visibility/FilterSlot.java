package dev.slopium.visibility;

/** Assigned once during client setup. Zero is reserved for unlisted blocks. */
public interface FilterSlot {
    int slopium$filterSlot();
    void slopium$filterSlot(int slot);
}
