package dev.slopium.visibility;

/** Single binding. Wakeups invalidate the appointment before the next level pass. */
public interface ScheduledTicker {
    boolean slopium$asleep();
}
