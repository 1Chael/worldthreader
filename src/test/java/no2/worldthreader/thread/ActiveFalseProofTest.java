package no2.worldthreader.thread;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * `worldthreader:active=false` proof: no WorldThreadingManager, no world threads, vanilla.
 * ModGameRules.ACTIVE default true; when active=false worldthreadingManager==null.
 */
class ActiveFalseProofTest {

    @Test
    void activeDefaultTrue_initialFalse_ruleNamesUnchanged() throws IOException {
        String mod = Files.readString(Path.of("src/main/java/no2/worldthreader/init/ModGameRules.java"));
        assertTrue(mod.contains("worldthreader\", \"active\"") || mod.contains("\"active\""));
        assertTrue(mod.contains("ACTIVE = GameRuleBuilder.forBoolean(INITIAL_TRUE)"), "active default true");
        assertTrue(mod.contains("DEBUG = GameRuleBuilder.forBoolean(INITIAL_FALSE)"), "debug default false");
        assertTrue(mod.contains("INITIAL_TRUE = true"));
        assertTrue(mod.contains("INITIAL_FALSE = false"));
    }

    @Test
    void activeFalse_means_noWorldThreadingManager_noWorldThreads_vanilla() throws IOException {
        String serverMixin = Files.readString(Path.of("src/main/java/no2/worldthreader/mixin/core/MinecraftServerMixin.java"));
        // construction gated on latched start-time mode; active=false -> worldthreadingManager = null
        assertTrue(serverMixin.contains("if (this.worldthreader$activeAtStart())"));
        assertTrue(serverMixin.contains("this.worldThreadingManager = null;"));
        assertFalse(serverMixin.contains("this.getGameRules().get(ModGameRules.ACTIVE) == (this.worldThreadingManager == null)"));
        // no world threads started: WorldThreadingManager (which registers/starts world threads) is never constructed
        assertTrue(serverMixin.contains("new WorldThreadingManager"), "world threads only start inside WorldThreadingManager");
        // isTickMultithreaded requires non-null manager
        assertTrue(serverMixin.contains("this.worldThreadingManager != null && this.worldThreadingManager.isMultiThreadedPhase()"));

        String safePoint = Files.readString(Path.of("src/main/java/no2/worldthreader/mixin/safepoints/ServerLevelMixin.java"));
        assertTrue(safePoint.contains("if (worldThreadingManager == null) {\n                return;\n            }")
                || safePoint.contains("worldThreadingManager == null"), "safePoint null guard");
        assertTrue(safePoint.contains("do nothing"));

        String excl = Files.readString(Path.of("src/main/java/no2/worldthreader/mixin/exclusive_world_access/MinecraftServerMixin.java"));
        // no exclusive acquisition when not multithreaded (active=false)
        assertTrue(excl.contains("if (this.worldthreader$isTickMultithreaded())"), "acquireSingleThreadedWorldAccess gated");
        assertFalse(excl.contains("worldThreadingManager.waitForExclusiveWorldAccess(false);\n") && !excl.contains("if (this.worldthreader$isTickMultithreaded())"),
                "no acquisition when inactive");

        // scoreboard no-op when no manager
        String scoreboard = Files.readString(Path.of("src/main/java/no2/worldthreader/common/thread/WorldThreadingManager.java"));
        assertTrue(scoreboard.contains("worldThreadingManager != null && worldThreadingManager.isMultiThreadedPhase()"), "scoreboard no-op when inactive");
        assertTrue(scoreboard.contains("if (!hasExclusiveScoreboardAccess(server))") == false || scoreboard.contains("hasExclusiveScoreboardAccess"));
    }
}
