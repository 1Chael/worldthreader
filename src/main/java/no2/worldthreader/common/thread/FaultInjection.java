package no2.worldthreader.common.thread;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * TEST-ONLY fault injection for Step 4C hang probing. **Never active in production builds**: it
 * does nothing unless the system property {@code worldthreader.faultInjection.enabled=true} is
 * passed on the JVM command line (the probe script sets it; no production launcher does). It is
 * not on any mod API and does not mutate game state.
 */
public final class FaultInjection {

    public static final boolean ENABLED = Boolean.getBoolean("worldthreader.faultInjection.enabled");
    public static final String HANG_PHASE = "inject-hang";
    public static final String PHASE = System.getProperty("worldthreader.faultInjection.phase", "");
    public static final String DIMENSION = System.getProperty("worldthreader.faultInjection.dimension", "");
    public static final boolean ONE_SHOT = Boolean.getBoolean("worldthreader.faultInjection.oneShot");
    public static final int TARGET_INDEX = Integer.getInteger("worldthreader.faultInjection.targetIndex", 0);

    private static final AtomicBoolean fired = new AtomicBoolean(false);

    private FaultInjection() {}

    /**
     * Throws a {@code RuntimeException} at {@code phase} if injection is enabled and matches.
     * {@code location} is a stable tag; no gameplay effect when disabled.
     */
    /** Test-only CONTROL-B: parks this thread forever (no game-state change; only if enabled + phase matches). */
    public static void maybeHang(String phase, String location) {
        if (!ENABLED) return;
        if (!HANG_PHASE.equals(phase) && !PHASE.equals(phase)) return;
        if (!DIMENSION.isEmpty() && !DIMENSION.equals(location)) return;
        if (ONE_SHOT && !fired.compareAndSet(false, true)) return;
        java.util.concurrent.locks.LockSupport.park();
    }

    public static void maybeThrow(String phase, String location) {
        if (!ENABLED) return;
        if (!PHASE.isEmpty() && !PHASE.equals(phase)) return;
        if (!DIMENSION.isEmpty() && !DIMENSION.equals(location)) return;
        if (ONE_SHOT && !fired.compareAndSet(false, true)) return;
        throw new RuntimeException("Worldthreader fault injection: phase=" + phase + " location=" + location);
    }
}
