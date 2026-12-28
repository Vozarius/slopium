package dev.slopium.visibility;

/** Counts accepted requests, not live particles. Reset once per ParticleEngine tick. */
public final class EmissionBudget {
    private int used;
    private int requests, expected;
    private double phase;
    public void reset() { used = requests = expected = 0; phase = 0; }

    /** Sample the incoming stream once, before insertion. No live particle is re-rolled.
     * A random offset per tick prevents persistent bias towards early emitters. */
    public void nextTick() {
        nextTick(java.util.concurrent.ThreadLocalRandom.current().nextDouble());
    }
    public void nextTick(double offset) {
        expected = requests;
        used = requests = 0;
        phase = offset;
    }
    public boolean full(int limit) { return used >= limit; }
    /** Leave the last three quarters available for nearby and non-debris effects. */
    public boolean reserveForNearby(int limit) { return used >= (limit + 3) / 4; }
    public boolean allow(int limit) {
        requests++;
        if (full(limit)) return false;
        if (expected > limit) {
            phase += (double) limit / expected;
            if (phase < 1) return false;
            phase -= 1;
        }
        used++;
        return true;
    }
}
