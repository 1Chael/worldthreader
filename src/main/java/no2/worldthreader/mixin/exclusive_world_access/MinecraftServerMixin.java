package no2.worldthreader.mixin.exclusive_world_access;

import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import no2.worldthreader.common.mixin_support.interfaces.MinecraftServerExtended;
import no2.worldthreader.common.thread.FaultInjection;
import no2.worldthreader.common.thread.WorldThreadingManager;
import net.minecraft.server.MinecraftServer;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import no2.worldthreader.WorldThreaderMod;

@Mixin(MinecraftServer.class)
public abstract class MinecraftServerMixin implements MinecraftServerExtended {

    @Shadow @Final private Map<ResourceKey<Level>, ServerLevel> levels;

    @Override
    public ServerLevel worldthreader$getLevelUnsynchronized(ResourceKey<Level> key) {
        return this.levels.get(key);
    }

    @Unique
    private static final Set<String> WORLDTHREADER$nonParticipantWarned = ConcurrentHashMap.newKeySet();

    @Unique
    private void acquireSingleThreadedWorldAccess() {
        if (this.worldthreader$isTickMultithreaded()) {
            WorldThreadingManager worldThreadingManager = Objects.requireNonNull(this.worldthreader$getThreadingManager());
            // Fix A: only participants (world threads + main server thread) may take exclusive access.
            // A non-participant can never reach a release point; granting it exclusive would leak and hang.
            // It gets vanilla, non-exclusive behavior. This is the only Fix A behavior change.
            if (!worldThreadingManager.isParticipant(Thread.currentThread())) {
                worldthreader$warnNonParticipant(worldThreadingManager);
                return; // vanilla
            }
            worldThreadingManager.waitForExclusiveWorldAccess(false);
        }
    }

    @Unique
    private void worldthreader$warnNonParticipant(WorldThreadingManager worldThreadingManager) {
        try {
            StackTraceElement[] stack = Thread.currentThread().getStackTrace();
            String caller = stack.length > 3 ? stack[3].toString() : "unknown";
            // ONE rate-limited warning per distinct caller, with the stack. Caller stack captured (rare).
            if (WORLDTHREADER$nonParticipantWarned.add(caller + '@' + Thread.currentThread().getName())) {
                StringBuilder sb = new StringBuilder(512);
                sb.append("Worldthreader Fix A: non-participant thread '").append(Thread.currentThread().getName())
                        .append("' called an injected exclusive getter; granting VANILLA non-exclusive access ")
                        .append("(it can never reach a release point; exclusive would leak). It sees state mid-tick. caller=")
                        .append(caller);
                for (StackTraceElement e : stack) sb.append(System.lineSeparator()).append("    at ").append(e);
                WorldThreaderMod.LOGGER.warn(sb.toString());
            }
        } catch (Throwable ignored) {
            // diagnostics must never change behavior
        }
    }

    @Inject(
            method = "getAllLevels",
            at = @At("HEAD")
    )
    private void avoidParallelWorldAccess1(CallbackInfoReturnable<Iterable<ServerLevel>> cir) {
        // TEST-ONLY probe 'external-exclusive' (FaultInjection; never active in production).
        worldthreader$maybeSpawnExternalExclusive((MinecraftServer)(Object) this);
        this.acquireSingleThreadedWorldAccess();
    }

    @Unique
    private static final java.util.concurrent.atomic.AtomicBoolean WORLDTHREADER$externalSpawned =
            new java.util.concurrent.atomic.AtomicBoolean(false);

    @Unique
    private void worldthreader$maybeSpawnExternalExclusive(MinecraftServer server) {
        try {
            if (!FaultInjection.ENABLED) return;
            String phase = FaultInjection.PHASE;
            if (phase == null || !phase.startsWith("external-exclusive")) return;
            // only inject once multithreaded ticking is active (like the real post-Done hang; not constructor)
            if (!((MinecraftServerExtended)(Object) server).worldthreader$isTickMultithreaded()) return;
            if (!WORLDTHREADER$externalSpawned.compareAndSet(false, true)) return; // oneShot
            final String which = phase.substring("external-exclusive".length());
            // test-only injection logging (matches production harness contract)
            try {
                no2.worldthreader.common.thread.WorldThreadingManager wtm =
                        ((MinecraftServerExtended)(Object) server).worldthreader$getThreadingManager();
                boolean active = wtm != null;
                boolean tickMulti = ((MinecraftServerExtended)(Object) server).worldthreader$isTickMultithreaded();
                int worldThreads = wtm != null ? wtm.numberOfLevels() : -1;
                System.out.println("FAULT-INJECT fired phase=" + phase + " dim=unknown thread=" + Thread.currentThread().getName());
                System.out.println("FAULT-INJECT external-exclusive active=" + active + " isTickMultithreaded=" + tickMulti
                        + " worldThreads=" + worldThreads + " target=" + (which.isEmpty() ? "getAllLevels" : which));
            } catch (Throwable ignored) {}
            Thread t = new Thread(() -> {
                try {
                    if (which.equals("getFunctions")) { server.getFunctions(); }
                    else if (which.equals("overworld")) { server.overworld(); }
                    else { server.getAllLevels(); }
                    System.out.println("FAULT-INJECT external-exclusive returned thread=DefaultDispatcher-test");
                    // then idle forever, no safe point (real hang shape)
                    java.util.concurrent.locks.LockSupport.park();
                } catch (Throwable ignored) {}
            }, "DefaultDispatcher-test");
            t.setDaemon(true);
            t.start();
        } catch (Throwable ignored) {
            // test-only; never affects production
        }
    }

    @Inject(
            method = "getLevel(Lnet/minecraft/resources/ResourceKey;)Lnet/minecraft/server/level/ServerLevel;",
            at = @At("HEAD")
    )
    private void avoidParallelWorldAccess2(ResourceKey<Level> key, CallbackInfoReturnable<@Nullable ServerLevel> cir) {
        if (this.worldthreader$isTickMultithreaded()) {
            WorldThreadingManager worldThreadingManager = Objects.requireNonNull(this.worldthreader$getThreadingManager());
            if (!worldThreadingManager.isWorldThread(Thread.currentThread())) {
                //Whatever is happening here, it is an offthread access that this mod did not cause.
                // Future: Allow non-world threads to also acquire single threaded world access!
                return;
            }
            //If the thread is accessing its own world, that is fine. Otherwise, acquire exclusive access
            if (!worldThreadingManager.isWorldThreadOf(key)) {
                this.acquireSingleThreadedWorldAccess();
            }
        }
    }

    @Inject(
            method = "overworld()Lnet/minecraft/server/level/ServerLevel;",
            at = @At("HEAD")
    )
    private void avoidParallelWorldAccess3(CallbackInfoReturnable<ServerLevel> cir) {
        this.acquireSingleThreadedWorldAccess();
    }

    @Inject(
            method = {"getPackRepository", "getCommandStorage", "getCustomBossEvents", "getFunctions"},
            at = @At("HEAD")
    )
    private void avoidParallelServerDataAccess(CallbackInfoReturnable<ServerLevel> cir) {
        this.acquireSingleThreadedWorldAccess();
    }
}
