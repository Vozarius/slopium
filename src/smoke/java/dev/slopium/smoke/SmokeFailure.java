package dev.slopium.smoke;

/** Test-only request consumed by the NV rendering mixin. */
public final class SmokeFailure {
    private SmokeFailure() {}
    public static volatile boolean failNextNvDraw;
}
