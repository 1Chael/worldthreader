package no2.worldthreader.common.thread;

/**
 * Per-world-thread progress, published for the stall watchdog. No locks; no allocation on the hot
 * path. `lastProgressNanos` and `phase` are `volatile`. The watchdog only reads; it never mutates
 * game state, never interrupts, and never calls into vanilla.
 */
public final class WorldThreadProgress {

    private final Thread thread;
    private volatile long lastProgressNanos = System.nanoTime();
    private volatile String phase = "INIT";
    // Debug-gated metrics. Atomics only; no per-tick allocation. Cheap volatile
    // updates also happen when debug=false, matching existing `touch` hot path;
    // summaries are only emitted when worldthreader:debug=true.
    private final java.util.concurrent.atomic.AtomicLong barrierWaitNanos = new java.util.concurrent.atomic.AtomicLong();
    private final java.util.concurrent.atomic.AtomicLong tickNanos = new java.util.concurrent.atomic.AtomicLong();

    public WorldThreadProgress(Thread thread) {
        this.thread = thread;
    }

    public Thread thread() {
        return this.thread;
    }

    public void touch(String phase) {
        this.phase = phase;
        this.lastProgressNanos = System.nanoTime();
    }

    public long lastProgressNanos() {
        return this.lastProgressNanos;
    }

    public String phase() {
        return this.phase;
    }

    public void addBarrierWaitNanos(long nanos) { if (nanos > 0) this.barrierWaitNanos.addAndGet(nanos); }
    public void addTickNanos(long nanos) { if (nanos > 0) this.tickNanos.addAndGet(nanos); }
    public long barrierWaitNanos() { return this.barrierWaitNanos.get(); }
    public long tickNanos() { return this.tickNanos.get(); }
}
