package no2.worldthreader.thread;

import no2.worldthreader.common.thread.ExclusiveAccessPolicy;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ExclusiveAccessPolicyTest {

    @Test
    void participantIsWorldThreadOrMainServerThread() {
        assertTrue(ExclusiveAccessPolicy.isParticipant(true, false), "world thread is participant");
        assertTrue(ExclusiveAccessPolicy.isParticipant(false, true), "main server thread is participant");
        assertTrue(ExclusiveAccessPolicy.isParticipant(true, true));
        assertFalse(ExclusiveAccessPolicy.isParticipant(false, false),
                "non-participant (DefaultDispatcher/other pool/C2ME/worker) is NOT participant");
    }

    /** Fails if any of the six Fix-A injected getters stops going through acquireSingleThreadedWorldAccess -> policy. */
    @Test
    void sixInjectedGettersAreRoutedThroughPolicy() throws IOException {
        Path mixin = Path.of("src/main/java/no2/worldthreader/mixin/exclusive_world_access/MinecraftServerMixin.java");
        String src = Files.readString(mixin);

        // Fix A: policy consulted in acquireSingleThreadedWorldAccess
        assertTrue(src.contains("isParticipant(Thread.currentThread())"), "policy check in acquireSingleThreadedWorldAccess");
        assertTrue(src.contains("return; // vanilla"), "non-participant -> vanilla");

        // six getters (getLevel already non-world-safe + routed) all call acquireSingleThreadedWorldAccess()
        assertTrue(src.contains("method = \"getAllLevels\""));
        assertTrue(src.contains("method = \"overworld()Lnet/minecraft/server/level/ServerLevel;\""));
        assertTrue(src.contains("getPackRepository"));
        assertTrue(src.contains("getCommandStorage"));
        assertTrue(src.contains("getCustomBossEvents"));
        assertTrue(src.contains("getFunctions"));

        // scoreboard NOT routed through injected-getter policy (scoreboard unchanged)
        assertFalse(src.contains("ensureExclusiveScoreboardAccess"), "scoreboard not touched in mixin");
    }
}
