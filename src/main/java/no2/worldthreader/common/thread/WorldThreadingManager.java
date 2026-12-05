package no2.worldthreader.common.thread;

import it.unimi.dsi.fastutil.objects.Object2ReferenceOpenHashMap;
import it.unimi.dsi.fastutil.objects.Reference2ReferenceMap;
import net.minecraft.CrashReport;
import net.minecraft.CrashReportCategory;
import net.minecraft.ReportedException;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import no2.worldthreader.WorldThreaderMod;
import no2.worldthreader.common.ServerWorldTicking;
import no2.worldthreader.common.WorldThreaderTickPhase;
import no2.worldthreader.common.interdimensional.InterdimensionalEntityInfo;
import no2.worldthreader.common.mixin_support.interfaces.MinecraftServerExtended;
import no2.worldthreader.common.mixin_support.interfaces.ServerWorldExtended;

import java.util.Collection;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Phaser;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static no2.worldthreader.init.ModGameRules.INITIAL_FALSE;

public class WorldThreadingManager {

	/**
	 * Per-server debug flag. It is synchronized from the {@code worldthreader:debug} game rule on
	 * the main thread before the parallel phase and read by the dimension threads, hence
	 * {@code volatile}. Deliberately not static: a restarted integrated server or several server
	 * instances must not share debug state.
	 */
	private volatile boolean debug = INITIAL_FALSE;

	private final MinecraftServer server;
	private final Phaser tickBarrier;
	private final Phaser withinTickBarrier;
	private final WorldThreadSet worldThreadSet;
	private final java.util.Map<Thread, WorldThreadProgress> progressByThread = new java.util.concurrent.ConcurrentHashMap<>();
	private volatile StallWatchdog watchdog;


	private final AtomicInteger threadsRequestingExclusiveWorldAccess = new AtomicInteger();

	private final Semaphore yieldingLevels = new Semaphore(0); //Usually 0, unless threads are currently trying to give the world to another thread which hasn't acquired it yet
	private final Semaphore reacquireLevels = new Semaphore(0); //Usually 0, unless a thread is currently giving back its exclusive world access to the world threads


	//This variable is only modified by the owner of the permit from the semaphore (using the semaphore like a mutex)
	private final AtomicReference<Thread> threadWithExclusiveWorldAccess = new AtomicReference<>(null);

	// Fix B: set on terminate()/handleCrash(); parked threads must wake and exit. No bounded reclaim.
	private volatile boolean exclusiveAccessPoisoned = false;

	// Fix A diagnostics: capture caller stack at acquisition; for stall report. No behavior change.
	private volatile StackTraceElement[] exclusiveAcquisitionStack = null;

	private boolean isMultiThreadedPhase = false;
	private CrashReport crashReport;

    public final Object2ReferenceOpenHashMap<UUID, PlayerInfo> lastPlayerInfos = new Object2ReferenceOpenHashMap<>();
    private InterdimensionalEntityInfo interdimensionalEntityInfo;


    public WorldThreadingManager(MinecraftServer server) {
		WorldThreaderMod.initializeBeforeThreading(server);

		this.server = server;
		this.tickBarrier = new Phaser();
		this.withinTickBarrier = new Phaser();
		this.tickBarrier.register();

		this.worldThreadSet = new WorldThreadSet();

		Iterable<ServerLevel> worlds = this.server.getAllLevels();
		for (ServerLevel world : worlds) {
			ThreadOwnedObject[] worldThreadOwned = {((ThreadOwnedObject) world), (ThreadOwnedObject) world.getChunkSource()};
			Thread worldThread = new Thread(() -> ServerWorldTicking.runWorldThread(server, this, world, worldThreadOwned));
			ThreadHelper.setWorldThreadName(worldThread, world);
			this.worldThreadSet.register(worldThread, world.dimension(), worldThreadOwned);
			this.progressByThread.put(worldThread, new WorldThreadProgress(worldThread));
			this.tickBarrier.register();
			this.withinTickBarrier.register();
		}
		// Start only after every registration above, so a world thread never observes a
		// partially constructed thread set (R-01).
		this.worldThreadSet.startAll();
		// Low-overhead, report-only stall watchdog. No behavior change on a healthy server.
		try {
			java.nio.file.Path crashReports = this.server.getServerDirectory().resolve("crash-reports");
			this.startWatchdog(15_000_000_000L, 1000L, crashReports);
		} catch (Throwable ignored) {
			// watchdog must never affect gameplay
		}
	}

	/** Per-thread progress; no locks, no allocation. No-op on non-world threads. */
	public void worldthreader$touch(String phase) {
		WorldThreadProgress progress = this.progressByThread.get(Thread.currentThread());
		if (progress != null) {
			progress.touch(phase);
		}
	}

	public void startWatchdog(long thresholdNanos, long pollMillis, java.nio.file.Path crashReportsDir) {
		if (this.watchdog != null) {
			return;
		}
		try {
			java.nio.file.Files.createDirectories(crashReportsDir);
		} catch (Exception ignored) {
		}
		this.watchdog = new StallWatchdog(this::watchdogSnapshot, (report) -> {
			WorldThreaderMod.LOGGER.warn("Worldthreader stall watchdog:\n{}", report);
			try {
				java.nio.file.Path out = crashReportsDir.resolve("worldthreader-stall-" + System.currentTimeMillis() + ".txt");
				java.nio.file.Files.writeString(out, report);
			} catch (Exception ignored) {
			}
		}, thresholdNanos, pollMillis);
		this.watchdog.start();
	}

	public void stopWatchdog() {
		StallWatchdog w = this.watchdog;
		if (w != null) {
			w.stop();
			this.watchdog = null;
		}
	}

	private StallWatchdog.Snapshot watchdogSnapshot() {
		return new StallWatchdog.Snapshot(
				new java.util.ArrayList<>(this.progressByThread.values()),
				phaserSnapshot("tickBarrier", this.tickBarrier),
				phaserSnapshot("withinTickBarrier", this.withinTickBarrier),
				new StallWatchdog.ExclusiveState(
						String.valueOf(this.threadWithExclusiveWorldAccess.get()),
						this.threadsRequestingExclusiveWorldAccess.get(),
						this.yieldingLevels.availablePermits(),
						this.reacquireLevels.availablePermits(),
						holderNotParticipant(),
						formatAcquisitionStack()));
	}

	private boolean holderNotParticipant() {
		Thread holder = this.threadWithExclusiveWorldAccess.get();
		return holder != null && !isParticipant(holder);
	}

	private String formatAcquisitionStack() {
		StackTraceElement[] stack = this.exclusiveAcquisitionStack;
		if (stack == null || stack.length == 0) return null;
		StringBuilder sb = new StringBuilder(512);
		for (StackTraceElement e : stack) sb.append(System.lineSeparator()).append("    at ").append(e);
		return sb.toString();
	}

	private static StallWatchdog.BarrierState phaserSnapshot(String name, Phaser phaser) {
		return new StallWatchdog.BarrierState(name, phaser.getPhase(), phaser.getRegisteredParties(),
				phaser.getArrivedParties(), phaser.getUnarrivedParties(), phaser.isTerminated());
	}

	public int numberOfLevels() {
		return this.worldThreadSet.size();
	}

	public boolean isDebug() {
		return this.debug;
	}

	public void setDebug(boolean debug) {
		this.debug = debug;
	}

	/**
	 * Reads the debug flag of the server that owns {@code level}. There is no shared static flag,
	 * so two server instances (or a restarted integrated server) keep independent state.
	 */
	public static boolean isDebugging(ServerLevel level) {
		return level.getServer() != null
				&& ((MinecraftServerExtended) level.getServer()).worldthreader$getThreadingManager() instanceof WorldThreadingManager manager
				&& manager.isDebug();
	}

	public static void ensureExclusiveScoreboardAccess(MinecraftServer server) {
		WorldThreadingManager worldThreadingManager = ((MinecraftServerExtended) server).worldthreader$getThreadingManager();
		if (worldThreadingManager != null && worldThreadingManager.isMultiThreadedPhase()) {
			// Scoreboard diagnostics (NO behavior change; scoreboard exclusivity unchanged).
			// When a NON-participant takes exclusive access through the scoreboard path, log ONE
			// rate-limited warning with caller stack; acquisition stack is captured by
			// waitForExclusiveWorldAccess for the stall report. If this path is ever the leak,
			// the next report names it. NOT auto-disabling anything; NOT converting hang->exception.
			Thread current = Thread.currentThread();
			if (!worldThreadingManager.isParticipant(current)) {
				String caller;
				try {
					StackTraceElement[] stack = current.getStackTrace();
					caller = stack.length > 2 ? stack[2].toString() : "unknown";
					if (worldThreader$scoreboardNonParticipantWarned.add(caller + '@' + current.getName())) {
						StringBuilder sb = new StringBuilder(512);
						sb.append("Worldthreader scoreboard diagnostic: NON-participant thread '").append(current.getName())
								.append("' called ensureExclusiveScoreboardAccess; taking exclusive access anyway (scoreboard behavior UNCHANGED). ")
								.append("A thread that can never reach a release point would leak; acquisition stack recorded for stall report. caller=")
								.append(caller);
						for (StackTraceElement e : stack) sb.append(System.lineSeparator()).append("    at ").append(e);
						WorldThreaderMod.LOGGER.warn(sb.toString());
					}
				} catch (Throwable ignored) {
					// diagnostics must never change behavior
				}
			}
            worldThreadingManager.waitForExclusiveWorldAccess(false);
        }
	}

	private static final Set<String> worldThreader$scoreboardNonParticipantWarned = ConcurrentHashMap.newKeySet();

	public static void crashIfNoExclusiveScoreboardAccess(MinecraftServer server) {
		if (!hasExclusiveScoreboardAccess(server)) {
			throw new IllegalStateException("Worldthreader: Scoreboard operation requires exclusive scoreboard access!");
        }
	}

	public static boolean hasExclusiveScoreboardAccess(MinecraftServer server) {
		WorldThreadingManager worldThreadingManager = ((MinecraftServerExtended) server).worldthreader$getThreadingManager();
		if (worldThreadingManager != null && worldThreadingManager.isMultiThreadedPhase()) {
			Thread currentThread = Thread.currentThread();
			Thread thread = worldThreadingManager.threadWithExclusiveWorldAccess.get();
			return thread == currentThread;
		}
		return true;
	}

	public static boolean isPlacingReceivedTeleports(ServerLevel newLevel) {
		return isMultithreadingAndCorrectThreadForWorld(newLevel) && ((ServerWorldExtended) newLevel).worldthreader$getTickPhase() == WorldThreaderTickPhase.RECEIVE_TELEPORTS;
	}
	public static boolean isRecoveringTeleports(ServerLevel newLevel) {
		return isMultithreadingAndCorrectThreadForWorld(newLevel) && ((ServerWorldExtended) newLevel).worldthreader$getTickPhase() == WorldThreaderTickPhase.RECOVER_FAILED_TELEPORTS;
	}

	public static WorldThreadingManager get(Level level) {
		if (level instanceof ServerLevel serverLevel) {
			return ((MinecraftServerExtended) serverLevel.getServer()).worldthreader$getThreadingManager();
		}
		throw new IllegalArgumentException("Expected ServerLevel as argument!");
	}

	public boolean isMultiThreadedPhase() {
		return this.isMultiThreadedPhase;
	}

	public void setMultiThreadedPhase(boolean value) {
		this.isMultiThreadedPhase = value;
	}

	public boolean isWorldThread(Thread thread) {
		return this.worldThreadSet.isWorldThread(thread);
	}

	/** Fix A: participant = world thread OR main server thread. */
	public boolean isParticipant(Thread thread) {
		return ExclusiveAccessPolicy.isParticipant(
				isWorldThread(thread), thread == this.server.getRunningThread());
	}

    public boolean isWorldThreadOf(ResourceKey<Level> dimension) {
		return this.worldThreadSet.isWorldThreadOf(Thread.currentThread(), dimension);
	}

    public boolean isWorldThreadOf(ServerLevel serverLevel) {
		return this.isWorldThreadOf(serverLevel.dimension());
	}

	public static boolean isAccessibleForOtherThread(ServerLevel world) {
		return Thread.currentThread() != ((ThreadOwnedObject) world).worldthreader$getOwningThread();
	}

	public static boolean hasToAcquireExclusiveAccessBeforeAccessing(ServerLevel world) {
		return ((MinecraftServerExtended) world.getServer()).worldthreader$isTickMultithreaded() && WorldThreadingManager.isAccessibleForOtherThread(world);
	}

	public static boolean isWrongThreadForWorld(ServerLevel world) {
		WorldThreadingManager worldThreadingManager = ((MinecraftServerExtended) world.getServer()).worldthreader$getThreadingManager();
		return worldThreadingManager != null && worldThreadingManager.isMultiThreadedPhase() && !worldThreadingManager.isWorldThreadOf(world);
	}

	public static boolean isMultithreadingAndCorrectThreadForWorld(ServerLevel world) {
		WorldThreadingManager worldThreadingManager = ((MinecraftServerExtended) world.getServer()).worldthreader$getThreadingManager();
		return worldThreadingManager != null && worldThreadingManager.isMultiThreadedPhase() && worldThreadingManager.isWorldThreadOf(world);
	}

	public int tickBarrier() {
		return this.barrier(this.tickBarrier);
	}

	public void withinTickBarrier() {
		this.barrier(this.withinTickBarrier);
	}

	public boolean shouldKeepTickingThreaded() {
		return ((MinecraftServerExtended) this.server).worldthreader$shouldKeepTickingThreaded();
	}

	public void terminate() {
		this.tickBarrier.forceTermination();
		this.withinTickBarrier.forceTermination();
		this.releaseOrPoisonExclusiveAccess(); // Fix B
	}

	/** Fix B (not hot path): wake anything parked on exclusive access so nothing stays stranded on crash/terminate. */
	private void releaseOrPoisonExclusiveAccess() {
		this.exclusiveAccessPoisoned = true;
		this.threadsRequestingExclusiveWorldAccess.set(0);
		this.threadWithExclusiveWorldAccess.set(null);
		this.exclusiveAcquisitionStack = null;
		this.resetOwnershipOfAllThreadOwnedObjects();
		int wake = Math.max(1, this.numberOfLevels());
		this.yieldingLevels.release(wake);
		this.reacquireLevels.release(wake);
	}

	public void threadingSafePoint() {
		this.tryGiveAwayExclusiveWorldAccess();
		if (this.threadsRequestingExclusiveWorldAccess.get() > 0) {
			this.releaseLevel();
			this.reacquireLevel();
		}
	}

	public void releaseLevel() {
		FaultInjection.maybeThrow("in-release-level", Thread.currentThread().getName());
		if (this.exclusiveAccessPoisoned) { return; } // Fix B
		if (!this.isWorldThread(Thread.currentThread())) {
			throw new IllegalCallerException("Only level threads can release their level for other threads!");
		}
		this.yieldingLevels.release();
	}

	private void reacquireLevel() {
		FaultInjection.maybeThrow("in-reacquire-level", Thread.currentThread().getName());
		if (this.exclusiveAccessPoisoned) { return; } // Fix B
		if (!this.isWorldThread(Thread.currentThread())) {
			throw new IllegalCallerException("Only level threads can release reacquire their level after yielding!");
		}
		if (this.threadsRequestingExclusiveWorldAccess.get() == 0) {
			boolean b = this.yieldingLevels.tryAcquire();
			if (b) {
				return;
			}
			//If tryAcquire didn't work, it is guaranteed that we can reacquire below, since some other thread must have taken exclusive access
		}
		this.reacquireLevels.acquireUninterruptibly();
		if (this.exclusiveAccessPoisoned) { return; } // Fix B
	}

	/**
	 * Barrier, also includes a safe point, see {@link WorldThreadingManager#threadingSafePoint()}
	 *
	 * @param phaser the phaser used
	 * @return next phaser phase, negative if terminated
	 */
	private int barrier(Phaser phaser) {
        this.tryGiveAwayExclusiveWorldAccess();
		boolean threadOwnsLevel = this.isWorldThread(Thread.currentThread());
		if (threadOwnsLevel) {
			this.releaseLevel();
		}
        int phase = phaser.getPhase();
		this.worldthreader$touch("barrier-arrive");
		phaser.arrive();
		int nextPhase = phaser.awaitAdvance(phase);
		if (threadOwnsLevel) {
			this.reacquireLevel();
		}
		this.worldthreader$touch("barrier-done");
		return nextPhase;
	}

	/**
	 * For some reason a current thread wants to access a world that is not its own.
	 * To guarantee some level of thread-safety, we need to wait until the thread of the other world is not modifying
	 * its world - meaning that it ran into a barrier or also entered this function.
	 * For now, acquiring exclusive access for all worlds at once. This can probably be changed, but then some
	 * threads will have to give away their exclusive access when requesting even more exclusive access. Also, deadlocks
	 * may be possible unless requesting more exclusive access includes releasing all held exclusive access.
	 * <p>
	 * Once exclusive world access is ensured, we can proceed. Releasing the exclusive world access is not possible
	 * until this thread runs into a safe point, because we cannot know for how long the thread is going to access the worlds.
	 * <p>
	 * Assumptions:
	 * After each safe point the threads will no longer access the other worlds until this function is called again.
	 */
    public void waitForExclusiveWorldAccess(boolean noDebug) {
		FaultInjection.maybeThrow("in-exclusive-access", Thread.currentThread().getName());
		if (this.exclusiveAccessPoisoned) { return; } // Fix B
		Thread currentThread = Thread.currentThread();
		Thread thread = this.threadWithExclusiveWorldAccess.get();

		if (this.debug) {
			if (thread != currentThread) {
                WorldThreaderMod.LOGGER.info("Thread {} is requesting exclusive world access", currentThread);
				WorldThreaderMod.LOGGER.info("This slows down the game, but at least doesn't break it.");
				WorldThreaderMod.LOGGER.info("Current thread with exclusive world access: {}", thread);
			} else {
				WorldThreaderMod.LOGGER.info("Thread {} is using the exclusive world access again", currentThread);
			}
			WorldThreaderMod.LOGGER.info("Thread {} stacktrace for information:", currentThread);
			new Exception().printStackTrace();
		}
		if (thread == currentThread) {
			return;
		}

		this.threadsRequestingExclusiveWorldAccess.getAndIncrement();
		if (this.isWorldThread(currentThread)) {
			this.yieldingLevels.release(); //Release our own level first to avoid deadlocks
		}
		//In case other threads have not reacquired their level (e.g. due to being in a barrier), we have to acquire
		// those as well.
		int toAcquire = this.numberOfLevels();
		//Non-atomic acquiring is fine here, since threadsRequestingExclusiveWorldAccess != 0 is ensured here, and other
		// threads only release to the reacquireLevels semaphore when threadsRequestingExclusiveWorldAccess == 0
		int availableReacquirePermits = this.reacquireLevels.availablePermits();
		if (availableReacquirePermits > 0)
			if (this.reacquireLevels.tryAcquire(availableReacquirePermits)) {
				toAcquire -= availableReacquirePermits;
			}

		if (toAcquire > 0) {
			//If multiple threads try to acquire exclusive world access, all but one will block here
			this.yieldingLevels.acquireUninterruptibly(toAcquire); //Also have to acquire our own level after releasing before
		}


		this.threadWithExclusiveWorldAccess.set(currentThread);
		this.exclusiveAcquisitionStack = new Exception().getStackTrace(); // diagnostics

		//Now we have exclusive world access.
		this.setOwnershipOfAllThreadOwnedObjects(currentThread);
		if (this.debug) {
			WorldThreaderMod.LOGGER.info("Thread {} has acquired exclusive world access", currentThread.getName());
			WorldThreaderMod.LOGGER.info("Total threads requesting exclusive world access: {}", this.threadsRequestingExclusiveWorldAccess.get());
        }
    }

	private void setOwnershipOfAllThreadOwnedObjects(Thread currentThread) {
		this.worldThreadSet.forEachOwned((owner, threadOwnedObjects) -> {
			for (ThreadOwnedObject threadOwnedObject : threadOwnedObjects) {
				if (threadOwnedObject != null) {
					threadOwnedObject.worldthreader$setOwningThread(currentThread);
				}
			}
		});
    }

	private void resetOwnershipOfAllThreadOwnedObjects() {
        this.worldThreadSet.forEachOwned((owner, threadOwnedObjects) -> {
            for (ThreadOwnedObject threadOwnedObject : threadOwnedObjects) {
                if (threadOwnedObject != null) {
                    threadOwnedObject.worldthreader$setOwningThread(owner);
                }
            }
        });
    }

    public void tryGiveAwayExclusiveWorldAccess() {
		if (this.exclusiveAccessPoisoned) { return; } // Fix B
		Thread thread = this.threadWithExclusiveWorldAccess.get();
		if (thread != null && thread == Thread.currentThread()) {
			this.resetOwnershipOfAllThreadOwnedObjects();
			int threadsRequestingExclusiveAccess = this.threadsRequestingExclusiveWorldAccess.decrementAndGet();
			if (this.debug) {
				WorldThreaderMod.LOGGER.info("Thread {} releasing exclusive world access", thread.getName());
				WorldThreaderMod.LOGGER.info("Other threads waiting for exclusive world access: {}", threadsRequestingExclusiveAccess);
			}
			this.threadWithExclusiveWorldAccess.set(null);
			this.exclusiveAcquisitionStack = null;
			int levelsToRelease = this.numberOfLevels();

			if (threadsRequestingExclusiveAccess == 0) {
				if (this.isWorldThread(thread)) {
					levelsToRelease--;
				}
				//Give back levels to the level threads
				this.reacquireLevels.release(levelsToRelease);
			} else {
				//Yield all levels again to allow waiting thread to progress
				this.yieldingLevels.release(levelsToRelease);
				if (this.isWorldThread(thread)) {
					this.reacquireLevel();
				}
			}
        }
    }


	public synchronized void handleCrash(CrashReport crashReport) {
		if (this.crashReport == null) {
			this.crashReport = crashReport;
			this.tickBarrier.forceTermination(); //Destroy the tick barrier to prevent all threads from entering a new tick and to wake up the main thread.
            //The main thread will call throwCrashReportIfPresent()
			this.releaseOrPoisonExclusiveAccess(); // Fix B
		} else {
			this.crashReport.addCategory("Crashing while already crashing").setDetail("Crash Report", crashReport);
		}
	}

	public void throwCrashIfPresent() {
		if (this.crashReport != null) {
			System.err.println("Server crash report created. Giving threads a chance to finish gracefully...");
			//Give all world threads the opportunity to finish gracefully.
			this.worldThreadSet.removeIf(thread -> {
				try {
					thread.join(1000);
				} catch (InterruptedException ignored) {

				}
				return !thread.isAlive();
			});
			this.withinTickBarrier.forceTermination();
			this.worldThreadSet.removeIf(thread -> {
				try {
					thread.join(1000);
				} catch (InterruptedException ignored) {

				}
				return !thread.isAlive();
			});

			if (!this.worldThreadSet.isEmpty()) {
				CrashReportCategory levelThreadsNotFinishedGracefully = this.crashReport.addCategory("Level threads not finished gracefully");
				this.worldThreadSet.forEach((thread, level) -> {
					//Append to crash report
					levelThreadsNotFinishedGracefully.setDetail("Level", level);
					levelThreadsNotFinishedGracefully.setDetail("Thread", thread);
					levelThreadsNotFinishedGracefully.setDetail("Stacktrace", thread.getStackTrace());
				});
			}
			throw new ReportedException(this.crashReport);
		}
	}

    public void updateThreadsafePlayerInfos(Collection<ServerPlayer> players) {
        this.lastPlayerInfos.clear();
		for (ServerPlayer player : players) {
            this.lastPlayerInfos.put(player.getUUID(), new PlayerInfo(player));
        }
    }

    public void updateThreadsafeUUIDInfos(Iterable<ServerLevel> allLevels) {
        this.interdimensionalEntityInfo = new InterdimensionalEntityInfo(allLevels);
    }

    public ServerLevel getUUIDLevel(UUID uUID, ServerLevel except) {
        for (Reference2ReferenceMap.Entry<ServerLevel, Set<UUID>> pair : this.interdimensionalEntityInfo.existingEntities().reference2ReferenceEntrySet()) {
            if (except != pair.getKey() && pair.getValue().contains(uUID)) {
                return pair.getKey();
            }
        }
        return null;
    }

	public record PlayerInfo(boolean dead, boolean removed, boolean wonGame,
							 GameType gameMode) {
        public PlayerInfo(ServerPlayer player) {
			this(player.isDeadOrDying(), player.isRemoved(), player.wonGame, player.gameMode());
        }
    }

	public boolean wasUUIDAPlayer(UUID uuid) {
		return this.lastPlayerInfos.containsKey(uuid);
	}

    public boolean wasPlayerAlive(UUID uuid, boolean fallback) {
        PlayerInfo playerInfo = this.lastPlayerInfos.get(uuid);
        return playerInfo == null ? fallback : !playerInfo.dead() && !playerInfo.removed();
    }

    public boolean wasPlayerDead(UUID uuid) {
        PlayerInfo playerInfo = this.lastPlayerInfos.get(uuid);
        return playerInfo != null && playerInfo.dead();
    }


    public boolean wasPlayerWonGame(UUID uuid) {
        PlayerInfo playerInfo = this.lastPlayerInfos.get(uuid);
        return playerInfo != null && playerInfo.wonGame();
    }

	public GameType getLastPlayerGameMode(UUID uuid) {
		PlayerInfo playerInfo = this.lastPlayerInfos.get(uuid);
		return playerInfo != null ? playerInfo.gameMode() : null;
	}

}
