package no2.worldthreader.thread;

import no2.worldthreader.common.thread.StallWatchdog;
import no2.worldthreader.common.thread.WorldThreadProgress;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 4B: the stall watchdog is report-only and names a simulated stalled thread; it stays silent on
 * a healthy thread. No Minecraft, no game state, no interrupts.
 */
class StallWatchdogTest {

    @Test
    void simulatedStalledThreadIsReportedByName() {
        Thread stalled = new Thread(() -> { }, "worldthreader_stalled_dimension");
        WorldThreadProgress progress = new WorldThreadProgress(stalled);
        // never touched after construction; threshold 0 -> any elapsed time counts as stalled.

        AtomicReference<String> captured = new AtomicReference<>();
        StallWatchdog watchdog = new StallWatchdog(
                () -> new StallWatchdog.Snapshot(List.of(progress), null, null,
                        new StallWatchdog.ExclusiveState(null, 0, 0, 0)),
                captured::set, 0L, 1000L);

        String report = watchdog.scanOnce();

        assertTrue(report != null, "a stalled thread must produce a report");
        assertTrue(report.contains("worldthreader_stalled_dimension"), "report must name the stalled thread: " + report);
        assertTrue(report.contains("exclusive world access"), report);
        assertTrue(report.contains("dumpAllThreads"), report);
        assertTrue(captured.get() != null, "report must be pushed to the sink");
    }

    @Test
    void healthyThreadIsSilent() {
        Thread thread = new Thread(() -> { }, "worldthreader_healthy_dimension");
        WorldThreadProgress progress = new WorldThreadProgress(thread);
        progress.touch("TICK");

        AtomicReference<String> captured = new AtomicReference<>();
        StallWatchdog watchdog = new StallWatchdog(
                () -> new StallWatchdog.Snapshot(List.of(progress), null, null, null),
                captured::set, 60_000_000_000L, 1000L);

        assertNull(watchdog.scanOnce(), "no report for a healthy thread");
        assertNull(captured.get());
    }
}
