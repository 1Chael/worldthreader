# REAL-FREEZE-ROP analysis

## Scope and source

- Server: Minecraft **26.2**, Worldthreader **3.1.0**, `worldthreader:active=true`, `worldthreader:debug=false`.
- Full log **not copied into git**: `/mnt/p5/Server/minecraft/rop_privilege/logs/latest.log`, 49,235 lines.
- Copied excerpts:
  - `startup-report.txt`: `Worldthreader` startup report.
  - `first-stall-plus-two.txt`: first `worldthreader-stall` report plus the next two (`09:56:03.430`, `09:56:04.894`, `09:56:06.295`).
  - `thread-dump-first-stall.txt`: first report + full `ThreadMXBean.dumpAllThreads(true,true)` portion available in log.
  - `SOURCE_LOG.txt`: original line ranges.
- No fault injection in this hang. No `ReportedException`, no `handleCrash`, no `forceTermination`, no `Crash report has been saved`.
- `worldthreaderMixinsDeclared=71`, `worldthreaderMixinsApplied=70`, `worldthreaderMixinsSkipped=0`, `worldthreaderMixinsFailed=0`, `worldthreaderMixinApplyErrors=[]`, `minecraftDependencyMismatch=[]`. The remaining not-yet-loaded/missing name is recorded in `FINDINGS.md`, not silently treated as applied.

## Classification

- **PROVEN hang:** repeated `worldthreader-stall` + persistent `WAITING` + wait-for cycle + `no-progress-for` growth; no progress, no `Server thread` tick completion.
- **STATIC mechanism:** `waitForExclusiveWorldAccess` increments `threadsRequestingExclusiveWorldAccess`, waits `acquireUninterruptibly`, sets `threadWithExclusiveWorldAccess`, and relies on `tryGiveAwayExclusiveWorldAccess` at a safe point. `reacquireLevel` waits `reacquireLevels.acquireUninterruptibly`. The only release is called by `threadingSafePoint`, `barrier`, or `delegateCrash`, and only by the current holder. `handleCrash`/`terminate` only force-terminate phasers; no semaphore release/reset.
- **SUSPECTED trigger:** exact `DefaultDispatcher-worker-5` call site/mod. `fabric-language-kotlin 1.13.12+kotlin.2.4.0`, `org_jetbrains_kotlinx_kotlinx-coroutines-core-jvm 1.11.0`, C2ME, ScalableLux, VMP, Lithium, servercore, alternate-current, Ledger, antixray, Krypton, FerriteCore are loaded in this run; none is proven causal by the log. `spark` `Timed out waiting for world statistics` is a symptom/correlation, not proof. **UNVERIFIED** `worldthreader:active=false` A/B. **UNVERIFIED** `JDK findDeadlockedThreads` monitor deadlock (it says `(none)`).
- `R-12` applies: non-world caller + third-party mods. Not auto-disabling anything.

## Per-thread state

| Thread | State / stack | Waiting for / proves |
|---|---|---|
| `DefaultDispatcher-worker-5` `Id=178` | `TIMED_WAITING`, `LockSupport.parkNanos`, `kotlinx.coroutines.scheduling.CoroutineScheduler$Worker.park/tryPark/runWorker/run`; `knot//kotlinx...`; **not** `worldthreader`, **not** `ServerLevel.safePoint`, **not** `tickBarrier`, **not** `delegateCrash`, no other monitor shown | **holder of exclusive world access**; `threadWithExclusiveWorldAccess=Thread[#178,DefaultDispatcher-worker-5,5,main]`; cannot reach release |
| `worldthreader_minecraft:overworld` `Id=221` | `WAITING`, `Semaphore.acquireUninterruptibly`, `WorldThreadingManager.reacquireLevel(...:291)`, `threadingSafePoint(...:267)`, `ServerLevel.safePoint`, `knot//...` | `reacquireLevels` permit; then `withinTickBarrier`; cannot arrive/release |
| `worldthreader_minecraft:the_nether` `Id=222` | `WAITING`, `Phaser.QNode`, `Phaser.awaitAdvance`, `WorldThreadingManager.barrier(...:309)`, `withinTickBarrier`, `tickThreaded`, `runWorldThread` | `withinTickBarrier` advance; missing `worldthreader_minecraft:overworld` arrival |
| `worldthreader_minecraft:the_end` `Id=223` | `WAITING`, `Phaser.QNode`, `Phaser.awaitAdvance`, `WorldThreadingManager.barrier(...:309)`, `withinTickBarrier`, `tickThreaded`, `runWorldThread` | `withinTickBarrier` advance; missing `worldthreader_minecraft:overworld` arrival |
| `Server thread` `Id=125` | `WAITING`, `Phaser.QNode`, `Phaser.awaitAdvance`, `WorldThreadingManager.barrier(...:309)`, `tickBarrier`, `MinecraftServer.tickChildren`, `tickServer`, `DedicatedServer.tickServer`, `MinecraftServer.runServer` | main `tickBarrier`; `registered=4 arrived=1 unarrived=3`; no `runAllTasks` while parked |
| `worldthreader-stall-watchdog` `Id=224` | `RUNNABLE`, `ThreadMXBean.dumpThreads0`, `dumpAllThreads`, `StallWatchdog.renderReport/scanOnce/run` | diagnostic thread only; report-only, no interruption/no repair |
| C2ME `c2me-worker-*`, `flowsched`, `com.ishland.c2me...`, `scalablelux-*`, `kotlinx.coroutines`, `DefaultExecutor`, `minecraft_* - Light`, Netty, other pools | mostly `WAITING/TIMED_WAITING` on their own pools/semaphores | not proof of causal mod; not counted as worldthreader `worldthreader-stall` progress |

`worldthreader-stall` `JDK findDeadlockedThreads=(none)`. This is **not** Java monitor deadlock; it is a **semaphore/phaser wait-for cycle**.

## Wait-for graph

```text
DefaultDispatcher-worker-5
  [idle; holds exclusive world access; never calls tryGiveAwayExclusiveWorldAccess]
      -> never releases reacquireLevels / never clears threadsRequestingExclusiveWorldAccess

worldthreader_minecraft:overworld
  [tryGiveAwayExclusiveWorldAccess does nothing: holder != current]
  -> reacquireLevel() waits reacquireLevels.availablePermits=0 (Semaphore.acquireUninterruptibly)
  -> cannot reach next withinTickBarrier / tickBarrier

worldthreader_minecraft:the_nether
  -> withinTickBarrier awaitAdvance
      -> needs worldthreader_minecraft:overworld arrival

worldthreader_minecraft:the_end
  -> withinTickBarrier awaitAdvance
      -> needs worldthreader_minecraft:overworld arrival

Server thread
  -> tickBarrier awaitAdvance
      -> needs worldthreader_minecraft:overworld + nether + end; only 1 arrived of 4
```

**No JDK monitor cycle.** `DefaultDispatcher-worker-5` is not blocked on `worldthreader`; it simply does not call release. `worldthreader_minecraft:overworld` is blocked before `withinTickBarrier`. The other two world threads + main are blocked behind it.

## Barrier counts (all three dumps, `phase=1221` / `withinTickBarrier phase=3662` in first)

`tickBarrier`: `registered=4`, `arrived=1`, `unarrived=3`, `terminated=false`. `arrived=1` is `Server thread`; `worldthreader_minecraft:overworld`, `the_nether`, `the_end` unarrived. `withinTickBarrier`: `registered=3`, `arrived=2`, `unarrived=1`, `terminated=false`. `arrived=2` are `the_nether` + `the_end`; `worldthreader_minecraft:overworld` `phase=barrier-done` cannot arrive again because it is blocked in `reacquireLevel`. Counts stay unchanged across the first stall + two after it; `no-progress-for=15s`, `16s`, `18s`, etc. grows.

## The single missing release

`WorldThreadingManager.tryGiveAwayExclusiveWorldAccess` `WorldThreadingManager.java:402-428`, called only from:

- `WorldThreadingManager.threadingSafePoint` `:263-269`,
- `WorldThreadingManager.barrier` `:300-314`,
- `ServerWorldTicking.delegateCrash` `:109-121`.

When `thread == Thread.currentThread()` it would `resetOwnershipOfAllThreadOwnedObjects`, `threadsRequestingExclusiveWorldAccess.decrementAndGet`, `threadWithExclusiveWorldAccess.set(null)`, then release `reacquireLevels` (`release(levelsToRelease)` when no requests; `yieldingLevels.release` + `reacquireLevel` when requests remain). `worldthreader_minecraft:overworld` is **not** the holder; `DefaultDispatcher-worker-5` **is**, and it has **no safe point**. `worldthreader_minecraft:overworld` is waiting for `reacquireLevels`; `handleCrash`/`terminate` `forceTermination` phasers cannot supply it. `threadsRequestingExclusiveWorldAccess=1`, `yieldingLevels.availablePermits=0`, `reacquireLevels.availablePermits=0`. The missing release is **`tryGiveAwayExclusiveWorldAccess()` by `DefaultDispatcher-worker-5`, releasing `reacquireLevels` for `worldthreader_minecraft:overworld` + clearing `threadsRequestingExclusiveWorldAccess`.** The proposed **Fix A** avoids letting non-participants acquire in the first place; **Fix B** hardens crash/terminate cleanup. Not applied in this evidence step.

## What ran just before

First stall `09:56:03.430`, 15s no progress. Before it: `09:56:01 spark-monitoring-2-thread-4 Timed out waiting for world statistics`, `09:55:57 spark-async-sampler-worker-3-thread-1 Timed out waiting for world statistics`, `09:55:47 wadawa` + `wadawa joined`, `09:55:43` creative, `09:55:41` survival, `09:55:38` spectator, `09:55:37` survival, `09:55:35` teleport, `09:55:33` teleport, `09:55:32 Can't keep up! ... 160 ticks behind`, `09:55:30 wadawa`, `09:55:24 spa`, `09:55:16 chael`, `09:55:09 Done (1.297s)`, `09:55:04 Geyser`, `09:54:59` initial save. No earlier `worldthreader-stall`, no crash before. **Candidates `SUSPECTED` only:** `fabric-language-kotlin` + `kotlinx.coroutines`, `spark`, `C2ME`, `ScalableLux`, `VMP`, `Lithium`, `servercore`, `alternate-current`, `Ledger`, `antixray`, `Krypton`, `FerriteCore`, `Geyser`, `voicechat`, `TAB`, `Essential Commands`, `Plan`, `LuckPerms`, `Ledger`, `Ksyxis`, `Floodgate`. No `DefaultDispatcher-worker-5 -> WorldThreadingManager` earlier stack in log; no trigger mod **PROVEN**.

## Fix proposal implied by evidence (not applied here)

**Fix A:** only **participants** (world threads + main server thread, i.e. `Server thread`/`MinecraftServer` passed through `tickBarrier`) may `waitForExclusiveWorldAccess`. Non-participants (`DefaultDispatcher-*`, other mod pools, C2ME/worker) get vanilla non-exclusive behavior for injected `getAllLevels`, `overworld`, `getPackRepository`, `getCommandStorage`, `getCustomBossEvents`, `getFunctions`, `getLevel`, and entity-reference exclusivity; one warning per distinct caller with stack, rate-limited. `active=false` unchanged. If a legitimate non-participant actually needs exclusivity for correctness, **STOP**; do not guess.

**Fix B:** `handleCrash` / `terminate` release or poison `yieldingLevels`, `reacquireLevels`, `threadWithExclusiveWorldAccess`, `threadsRequestingExclusiveWorldAccess` so crash cleanup cannot strand parked threads. Not hot path. `STOP AND ASK` was satisfied by explicit approval for Fix A/B in `real-freeze-rop` request; no new locks, no `synchronized`, no bounded reclaim, no auto-fallback, no gameplay/save change.

**Diagnostics:** non-participant acquisition captures caller stack; stall report records leaked lease + acquisition stack; `DefaultDispatcher` idle holder etc.
