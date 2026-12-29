package dev.slopium.visibility;

public interface TrackedBlockEntity {
    TickGate slopium$tickGate();
    VisibilityPool.Handle slopium$visibility();
    void slopium$resetHiddenState();
}

