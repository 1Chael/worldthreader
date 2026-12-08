package no2.worldthreader.thread;

import no2.worldthreader.common.WorldThreaderConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

@Timeout(20)
class WorldThreaderConfigTest {

    @TempDir Path temp;

    @Test
    void defaultsRoundTripAndValues() {
        WorldThreaderConfig defaults = WorldThreaderConfig.read(temp.resolve("missing.json"));
        assertTrue(defaults.activeAtStart());
        assertFalse(defaults.debug());
        assertEquals(60, defaults.boundedWaitSeconds());
        assertEquals(15, defaults.watchdogThresholdSeconds());

        WorldThreaderConfig c = WorldThreaderConfig.defaults();
        c.setActiveAtStart(false); c.setDebug(true); c.setBoundedWaitSeconds(120); c.setWatchdogThresholdSeconds(30);
        Path path = temp.resolve("worldthreader.json"); c.write(path);
        WorldThreaderConfig read = WorldThreaderConfig.read(path);
        assertFalse(read.activeAtStart()); assertTrue(read.debug()); assertEquals(120, read.boundedWaitSeconds()); assertEquals(30, read.watchdogThresholdSeconds());
    }

    @Test
    void invalidFileFallsBackToDefaults_withOneWarning() throws Exception {
        Path path = temp.resolve("worldthreader.json");
        Files.writeString(path, "{ invalid json");
        WorldThreaderConfig read = WorldThreaderConfig.read(path);
        assertTrue(read.activeAtStart()); assertFalse(read.debug()); assertEquals(60, read.boundedWaitSeconds()); assertEquals(15, read.watchdogThresholdSeconds());

        Files.writeString(path, "{\"activeAtStart\":\"false\",\"debug\":1,\"boundedWaitSeconds\":-1}");
        read = WorldThreaderConfig.read(path);
        assertTrue(read.activeAtStart(), "whole invalid file uses defaults, not partial unsafe values");
    }

    @Test
    void legacyActiveUsedOnlyWhenNoConfigFileExists() throws Exception {
        Path missing = temp.resolve("missing.json");
        assertFalse(WorldThreaderConfig.read(missing, false).activeAtStart());
        assertTrue(WorldThreaderConfig.read(missing, true).activeAtStart());
        Path present = temp.resolve("worldthreader.json"); Files.writeString(present, "{\"activeAtStart\":true}");
        assertTrue(WorldThreaderConfig.read(present, false).activeAtStart(), "new config wins over old saved gamerule");
    }

    @Test
    void noGameruleNamesRemainRegistered() throws Exception {
        String modRules = Files.readString(Path.of("src/main/java/no2/worldthreader/init/ModGameRules.java"));
        assertFalse(modRules.contains("\"debug\""));
        assertFalse(modRules.contains("\"bounded_wait_seconds\""));
        assertFalse(modRules.contains("DEBUG ="));
        assertFalse(modRules.contains("BOUNDED_WAIT_SECONDS"));
        assertTrue(modRules.contains("@Deprecated"), "legacy active read-only migration registration if kept");
    }
}
