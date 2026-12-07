# Claude action report — DimThreads reforks + Worldthreader

Analysis only. No production code. No Fix A/B. No WT `active`. No new locks. No push to WT. No `plan.md`. **Do not implement before user picks.** Local commits only.

## Current state

- WT `port/26.2`, `Worldthreader-3.1.0`, commit `ede05acb24b27aeccce89e31c8e5d0df8d0c6c68`. Build green. 
- Startup NPE fixed construction order + uncaught handler; stress 20/20. `10046` tests. 
- `worldthreader:active` **start-time only**. 
- Real `evidence.log`, `latest.log`; `/spawn` etc separate EC `+wt1`, not WT. 
- `docs/audit/DIMTHREADS_COMPARISON.md`, `docs/audit/IMPROVEMENT_PROPOSALS.md`, this. 
- `a320c61` note. 

## Source checked

Original `DimensionalThreading` **MIT** `WearBlackAllDay`, `ynf-mc` `sand-duper-fix`. 
Reforks read:
- **`SrRapero720/dimthreads`** `DimThreads Reforked`, `me.srrapero720.dimthread`, `1.20.1`, **LGPL-3.0**, README says MIT conflict. 
- **`CCr4ft3r/DimensionalThreading-Reforged`** `DimThreads Reforged`, `wearblackallday.dimthread`, `master`, **LGPL-3.0**. 
- `SrRapero720/dimthreads` docs `dimthread_active`, `dimthread_thread_count`, `dimthread_skip_crashing`. 
**No source copied.** 

## DimThreads refork details

**Threads:** pool; dimension per thread only if `thread_count >= DimensionCount+1`; main parked `awaitCompletion`. `activeCount`. 
**DimThreads Reforged** details UNVERIFIED vs checked `SrRapero`. **No MC26.2** checked. 

**Mixins:** checked `SrRapero` active `Entity`, `Level`, `MinecraftServer`, `ServerChunkCache`, `RedStoneWire`, `GameRules`, `IntegerValueAccessor`, third-party `ChunkEventListener`. No Scoreboard/POI/TeleportInbox/Scoreboard. 

**Shared:** `Level.mainThread`, `ServerChunkCache.mainThread`, `DimThread.swapThreadsAndRun`, no `finally`. 

**Crash:** `activeCount` `finally`, per-level `catch Throwable`, one `CrashInfo`, `crash()`, `DimConfig.IGNORE_TICK_CRASH`, `CrashInfo.report`. `dimthread_skip_crashing` not confirmed as registered key in checked source. Upstream `SrRapero` says experimental, world corruption. 

**Known issues:** portal; freezes/deadlocks; `ConcurrentModificationException`; datapack/function; mod conflicts C2ME/Lithium/Ledger/Spark/Carpet/POI/Arcade/MI. CONFIRMED issue list from tracker; per-current-MC UNVERIFIED. 

## Worldthreader relevant

- per-dimension `Thread`, `Phaser`, per-world registration, `ThreadHelper`, `ThreadOwnedObject`, `TeleportInbox`, `PlayerList`, `EntityReference`, `failedTeleports`, `Scoreboard`, `POI`, `dimension_change`. 
- `ForeignMixinScanner`, `COMPATIBILITY`, `C2ME`, `Lithium`, `Ledger`. 
- `StallWatchdog`. Real stall `tickBarrier registered=4 arrived=3 unarrived=1`, `withinTickBarrier`. 
- `WorkerFailureBreaker` separate not WT dimension containment. 

## What Claude should do if choosing DimThreads refork

1. **Stop** picking by popularity. Require MC26.2 + Fabric `1.20.1` vs `26.2` check. 
2. `git clone`, `git checkout` newest matching branch/tag. Keep `LGPL-3.0`, attribution. Separate server test dir. 
3. **Do not run DimThreads + Worldthreader simultaneously.** Baseline `vanilla`, `lithium`, `c2me`; test `dimthread_active=false`. 
4. Set `dimthread_thread_count` **DimensionCount+1=4**, verify actual `DimensionCount`. 
5. Reproduce `evidence.log` startup + `/spawn` etc. No claim. 
6. `./gradlew clean test build`, `test`, game tests. 
7. Benchmark `vanilla` vs DimThreads 5 runs fixed seed, synthetic per-dim. 

## What Claude should do in Worldthreader instead

**Highest safe investigation order** from `IMPROVEMENT_PROPOSALS.md`:
1. construction safe-publication test (done); 
2. startup CI stress; 
3. test `try/finally` + barrier + phase instrumentation with failure injection; 
4. measure `tickBarrier`, `withinTickBarrier`, exclusive hold, per-dimension imbalance; 
5. per-world-thread `FAILED` + last exception; 
6. per-dim test scoreboard/POI/entity/teleport/random/block-entity/function; 
7. mixin slim proposal, no removal without tests. 

**Bounded waits, `skipCrashing`, per-dimension quarantine, auto-fallback** need **approval** + safe correctness design. 

**No reliability claim** from DimThreads `skip_crashing`; trade uptime vs world corruption. 

## Test protocol for either mod

- `/spawn`,`/warp`,`/home` separate EC test doesn't test DimThreads. 
- `/tp`,`/spreadplayers`,`/respawn`,`/execute in`, portals, bed/anchor, entity moves, teleports. 
- `/scoreboard`, POI/villager, block entity, random, lighting, functions, datapacks, `/reload`. 
- respawn + dimension `ServerPlayer`, `EntityReference`, player swap. 
- no-dimension + never-changed/changed-returned/end/nether. 
- `CONTROL-A`, `ready=1`, `fired`, no scenario observing nothing. Hard timeout. 
- C2ME,Lithium,Ledger,Carpet,Spark,EC,Arcade,Spark. 
- S8 etc only if needed. 

## Report back

Findings `CONFIRMED/INFERRED/UNVERIFIED`, file:line, version, license, build/test counts, repro before/after, perf + spread, incompatibilities, commits. **No claims.** Stop and ask. 

**User note:** `DimThreads Reforks` wording maps to `DimThreads Reforked` + `DimThreads Reforged`. 
