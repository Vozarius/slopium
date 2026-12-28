package dev.slopium.visibility;

/** Per-object bounded state. Scheduling spreads wakeups over different ticks. */
public final class TickGate {
    private long hiddenSince = Long.MIN_VALUE;
    private long wakeUntil = Long.MIN_VALUE;

    public void resetHidden() { hiddenSince = Long.MIN_VALUE; }

    public void wake(long tick, int grace) {
        hiddenSince = Long.MIN_VALUE;
        wakeUntil = tick + grace;
    }

    public static int cityInterval(double distanceSq, int maximum) {
        // Keep the cadence of pre-25 profiles until the player opts into the longer interval.
        if (maximum > 10) return distanceSq < 24 * 24 ? 5 : distanceSq < 48 * 48 ? 10 : maximum;
        return distanceSq < 24 * 24 ? Math.min(3, maximum)
            : distanceSq < 48 * 48 ? Math.min(6, maximum) : maximum;
    }

    public static int grace(boolean city, int maximum, int configured) {
        return city && maximum > 10 ? Math.min(2, configured) : configured;
    }

    public boolean skip(long tick, boolean eligibleAndHidden, int grace, int interval, int phase) {
        if (!eligibleAndHidden || tick < wakeUntil) {
            hiddenSince = Long.MIN_VALUE;
            return false;
        }
        if (hiddenSince == Long.MIN_VALUE || tick < hiddenSince) hiddenSince = tick;
        if (tick - hiddenSince < grace || interval <= 1) return false;
        // Only divisibility matters, even with negative BlockPos hashes.
        // Constant divisors let the JIT avoid long division in the city profile.
        long slot = tick + phase;
        return switch (interval) {
            case 5 -> slot % 5 != 0;
            case 10 -> slot % 10 != 0;
            case 20 -> slot % 20 != 0;
            default -> slot % interval != 0;
        };
    }
}

