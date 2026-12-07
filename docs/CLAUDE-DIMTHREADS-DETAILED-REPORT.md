# Claude report — DimThreads reforks vs Worldthreader, after analysis

No implementation. No DimThreads code in Worldthreader. No Fix A/B. No `active`. No locks/exclusive. No push. `plan.md`. 

## Checkpoint / artifacts

- Keep **latest** `port/26.2`, commit `014c6e3`. 
- Current jar `/home/chael/Projects/worldthreader/build/libs/Worldthreader-3.1.0.jar`. 
- Checkpoint before DimThreads `eb9b25a` + temporary jar `/mnt/p5/pwr-external/Worldthreader-3.1.0-before-dimthreads-eb9b25a.jar`. **Not wanted; leave built.** 
- Pure original `mc26.2-3.1.0` + jar `/mnt/p5/pwr-external/Worldthreader-3.1.0-original-mc26.2.jar`. **Not wanted.** 
- `DimThreads` clones `/mnt/p5/pwr-external/...`, read-only analysis. 

## Source reviewed + verified versions

**Worldthreader:** MC26.2 Fabric `Worldthreader-3.1.0`, `worldthreaderMixinsDeclared=71`, currently **71 active mixins**. 

**Original DimThreads:** `WearBlackAllDay/DimensionalThreading`, MIT, `master`. **`ynf-mc/DimensionalThreading`, MIT, `sand-duper-fix`.** 

**Reforks:**
1. **`SrRapero720/dimthreads`** `DimThreads Reforked`, `me.srrapero720.dimthread`, `1.20.1`, **LGPL-3.0**, README MIT conflict. `DimThreads` `1.0.5`, Forge/Fabric other versions, not checked MC26.2. 
2. **`CCr4ft3r/DimensionalThreading-Reforged`** `DimThreads Reforged`, `wearblackallday.dimthread`, `master`, **LGPL-3.0**. Not checked MC26.2. 
3. **`SrRapero720/DimensionalThreading-Reforked`** `1.20.1`, LGPL-3.0. 
**No reuse; attribution/license unresolved if ever; approval.** 

## Licensing result

WT MIT; original DimThreads MIT; reforks checked **not MIT** but LGPL-3.0. No code copied. 

## DimThreads architecture (CONFIRMED from checked source; tag per refork; not run on 26.2)

**Threading/barriers:** `ThreadPool`, `ThreadPoolExecutor`, `activeCount`, `IntLatch`, `CountDownLatch`, `waitUntil`, `awaitCompletion`, `execute`, `finally` `activeCount.decrement`. `thread_count`; one dimension per thread only when pool has `DimensionCount + 1`. Main `tickChildren` parked. No hard timeout. 

**Sync:** `DimThread.swapThreadsAndRun` saves/restores `mainThread`, **no `finally`.** `IMutableMainThread`. `Level`, `ServerChunkCache`. `isSameThread`, `threadCheck`, `Level.thread`, exception checks rely on it. 

**Shared state:** `Entity`, `MinecraftServer`, `Level`, `ServerChunkCache`, `RedStoneWire`, `GameRules`, `IntegerValueAccessor`. `ChunkEventListener`. **No `ServerLevel`, `Scoreboard`, `PlayerScores`, `Objective`, teams, POI, `EntityReference`, `PlayerList`, `EntityList`, `TeleportInbox`.** 

**Cross-dimension:** no robust `TeleportedEntityInfo`, portals, teleport queues, `failedTeleports`, `recoverFailedTeleports`. Known portal + function/datapack + `ConcurrentModificationException`. 

**Failure:** per-level `try/catch`, store `CrashInfo`, `crash()`, `report`, `ForgeEventFactory` post-tick. `DimConfig.IGNORE_TICK_CRASH`; docs `dimthread_skip_crashing`. **Not confirmed registered in checked `SrRapero`**; experimental **world corruption**. No quarantine in baseline. 

**Lifecycle:** `dimthread_active`, `dimthread_thread_count`. `ServerManager`. `setThreadCount`, shutdown+replace pool if idle; throws in wrong phase; shutdown. `active` semantic differs; WT `active` start-time only. 

**Injection type:** `@Inject`, `@WrapOperation`, `@ModifyReceiver`, `@ModifyReturnValue`, accessor; hard injection; plugin `MixinPlugin`. 

**Issues:** freezes/deadlocks; `ConcurrentModificationException`; `Crash when multiple portal transport happens in same tick`; `Crash on ticking world`; `Crash after rejoining nether`; `failedTeleports`; `ConcurrentModificationException`; `ConcurrentModificationException`; datapacks/functions `tick.json`; `ConcurrentModificationException`; `freezes when GTCEU multiblock forms`; `Deadlock threads with many dimensional mods`; `back command crash`. 

## Worldthreader architecture

**Construction:** `WorldThreadingManager` per server. One `worldthreader_minecraft:<dimension>` thread per `ServerLevel`. Construction safe-publication order. No `DimThreads`. 

**Barriers:** `Phaser tickBarrier`, `withinTickBarrier`, registered world + main. `tickBarrier`, `withinTickBarrier`, `releaseLevel`, `reacquireLevel`, `tryGiveAwayExclusiveWorldAccess`, `threadingSafePoint`. **Approved change:** `try/finally`. 

**Cross-dimension:** `TeleportedEntityInfo`, `TeleportInbox`, `nonPassengerArriveInWorld`, `recoverFailedTeleports`, `failedTeleports`, `DimensionChangeHelper`, `PlayerList.respawn`, `ServerPlayer`, `EntityReference`, `PlayerData` interactions. 

**Shared state:** 71 mixin protections incl `threadsafe_scoreboard`, `fixes.entity_reference`, `fixes.poi`, `commands`, `ServerChunkCache`, `ServerLevel`, `Entity`, `PlayerList`. `Scoreboard`. 

**Crash reliability:** `handleCrash`, `delegateCrash`, `terminate`, `CrashReport`, `uncaught`, `Fix B poison`, `watchdog`. **Approved change:** per-world-thread `RUNNING/FAILED/TERMINATED`, lastException. Rejected skip/quarantine. `crashReport`. 

**Exclusive access:** `ExclusiveAccess`, `waitForExclusiveWorldAccess`, `releaseLevel`, `reacquireLevel`, `setOwner`, `resetOwnership`, `threadWithExclusiveWorldAccess`. Fix A not touched. 

**Bounded waits:** `worldthreader:bounded_wait_seconds` default60. `tickBarrier`, `withinTickBarrier`, `release...`, `acquire...` no unbounded `awaitAdvance`/`acquireUninterruptibly`. Timeout `watchdog.reportNow`, `handleCrash`. No auto-fallback. 

**Metrics:** debug-gated once/minute barrierWait + exclusiveHold + per-dimension tick, atomic, no per-tick allocation. 

## Comparison table

| Aspect | DimThreads reforks | Worldthreader | Consequence |
|---|---|---|---|
| Source stability | checked reforks not MC26.2; original `1.20.1`; LGPL | current MC26.2 + tests | test exact refork before choice |
| Threads | pool; dimension count vs `thread_count` | one per dimension | no starve dimensions WT |
| Barrier style | `IntLatch`; `Phaser` in some reforks; no timeout in checked | `Phaser` + `finally` + timeout | WT better reliability |
| Failure containment | optional experimental `skipCrashing`; no per-dim safe default | whole server crash; no quarantine; added per-thread health only | WT safer but less uptime |
| Shared mutable state | DimThreads insufficient for scoreboard/POI/entity | WT 71 mixins | WT compatibility cost + conflicts |
| Cross-dimension | incomplete | extensive + tested scenario | WT advantage |
| Hot-path overhead | reduced scheduling but shared-state races | per-dim + exclusive + safeguards | need measurement; no claim |
| Scoreboard | not in checked DimThreads | atomic scoreboard + teams | WT advantage |
| POI | not in checked DimThreads | POI hooks | WT advantage |
| Ownership | `mainThread` swapped | `ThreadOwnedObject` + `ThreadHelper` + `Fix A` | both; WT deeper |
| Lifecycle | `active`,`thread_count` runtime | `active` start-time; level add/remove | no runtime dimthread-style active WT |
| Profiler | none checked | `StallWatchdog`, `FaultInjection`, metrics | WT advantage diagnosis |
| Portal | known DimThreads bugs | `dimension_change` recover | WT advantage |
| Compatibility scan | `MixinPlugin`; known conflicts | `ForeignMixinScanner`, `COMPATIBILITY`, tiers in other mod | both conflict-prone |

## Five biggest differences

1. **Required protection vs minimalism.** DimThreads ~8 active checked mixins vs WT 71; WT needs shared-state work. 
2. **Dimension ticking.** DimThreads pool vs WT per-dim. 
3. **Cross-dimension.** WT has `TeleportInbox` + recovery; DimThreads doesn't. 
4. **Failure model.** DimThreads `activeCount` + optional `skipCrashing`; WT `handleCrash` + `terminate` + `Fix B`. 
5. **Gamerules.** DimThreads active/thread_count vs WT `active` start-time + debug + bounded_wait + additional_entity... 

## Ranked improvements (not implemented; `IMPROVEMENT_PROPOSALS.md`)

### Reliability
1. **Barrier `try/finally` + run-loop + `tickThreaded` + release/reacquire.** **DONE in approved round** `a955922`. Fix A/B no. 
2. **Per-thread `RUNNING/FAILED/TERMINATED` + last exception.** **DONE** `4fa8284`. 
3. **Bounded waits default60 + configurable + watchdog + existing `handleCrash`.** **DONE** `3fdff4b`. 
4. **More `FaultInjection` `slow-construct`, `between-within-tick-barriers`.** test only. 
5. **No per-dimension quarantine / skipCrashing.** **Rejected.** 

### Performance
1. **BarrierWait + exclusiveHold + per-dim.** **DONE diagnostic** `4371d3a`. 
2. **Measure barrier vs per-dim imbalance** no benchmark. 
3. **Inspect `ServerChunkCache.getChunk`, spawn, randomTick, POI, collision, `Long2Object`, `SetN`, `HashMap`, `ImmutableSet`.** no claim. 
4. **Tick-time balance overworld vs nether/end.** no. 
5. **No hot-path allocation; no new locks.** maintained. 

### Compatibility
1. **C2ME,Lithium,Ledger,EC,Carpet,Spark,POI,Arcade,MI, datapack/functions.** test. 
2. **Mixin slim split** no removal without tests. 
3. **Fewer hard injects** no. 
4. **Mod guidance** no. 
5. **Conflict check `ForeignMixinScanner`.** 

**What DimThreads does better:** `activeCount` `finally`, simple pool, `dimthread_skip_crashing` trade. 
**What WT does better:** correctness across dimension/shared state; `terminate`; barrier; scoreboard; POI; detection. 
**Not verified:** DimThreads refork on MC26.2; performance; exact `dimthread_skip_crashing` registration; `DimThreads Reforged` current source; full parity. 

## What Claude should do

- Keep `014c6e3`; rebuild; don't use original/pre-DimThreads jars. 
- No DimThreads checkout into WT; no LGPL contamination; no copying. 
- If choosing DimThreads refork separately, need MC26.2 matching version, `taskset -c0-3`, `dimthread_thread_count=4`, baseline `dimthread_active=false`, conflicts. 
- If improving WT, only approved reliability; no benchmarks in this round. 

## Verification `port/26.2`

`./gradlew build`, `jcstress`, smoke, startup-stress **20/20**, `CONTROL-A`, `between-within-tick-barriers`. **10053** test methods. No perf. 

**Sources:** `DIMTHREADS_COMPARISON`, `IMPROVEMENT_PROPOSALS`, `CLAUDE-DIMTHREADS-WORLDTHREADER-ACTION-REPORT`, `PROGRESS`. 
