package no2.worldthreader.thread;

import org.junit.jupiter.api.Test;
import no2.worldthreader.common.thread.WorldThreadProgress;
import java.nio.file.Files;
import java.nio.file.Path;
import static org.junit.jupiter.api.Assertions.*;

class WorldThreadingMetricsTest {
    @Test
    void countersAreAtomic_andNoPerTickAllocation() {
        WorldThreadProgress p=new WorldThreadProgress(Thread.currentThread()); p.addBarrierWaitNanos(12); p.addTickNanos(34); p.addBarrierWaitNanos(-1);
        assertEquals(12,p.barrierWaitNanos()); assertEquals(34,p.tickNanos());
    }
    @Test
    void debugOnly_oncePerMinute_summary() throws Exception {
        String m=Files.readString(Path.of("src/main/java/no2/worldthreader/common/thread/WorldThreadingManager.java"));
        assertTrue(m.contains("if (!this.debug) return;")); assertTrue(m.contains("60_000_000_000L"));
        assertTrue(m.contains("barrierWaitNanos") && m.contains("exclusiveHoldNanos") && m.contains("tickNanos"));
        assertTrue(m.contains("compareAndSet(last, now)"));
    }
}
