# `worldthreader:active` start-time-only analysis

Evidence tier: source observed + real-crash evidence. No Fix A/B changes. No new
locks. No push. `plan.md` untouched.

## Decision

`worldthreader:active` is read **once at server start**. It is fixed for the
server lifetime. Runtime `/gamerule worldthreader:active ...` does not switch
modes. It takes effect after restart.

## Feasibility: is saved value available before world-thread creation?

**Answer: YES, for a latch on first `tickChildren`.** 

- `ModGameRules.registerGameRules()` registers `ACTIVE` in `onInitialize`
  (`ModGameRules.java`).
- World gamerules are loaded before `MinecraftServer.tickChildren` runs. 
- `multiThreadWorldLoop` is a `@Redirect` into `tickChildren(...)`, target
  `MinecraftServer;getAllLevels`. On first tick it already calls
  `this.getGameRules().get(ModGameRules.ACTIVE)`.
- `WorldThreadingManager` world-thread creation happens **lazily** currently:
  `multiThreadWorldLoop` calls `replaceWorldThreadingManager()`; `new
  WorldThreadingManager(...)` calls `WorldThreaderMod.initializeBeforeThreading`
  **inside the constructor before threads are registered/started**. 

**Exact source lines (port/26.2):**

- `src/main/java/no2/worldthreader/mixin/core/MinecraftServerMixin.java`
  - L48-60 `replaceWorldThreadingManager()`
  - L55 `if (this.getGameRules().get(ModGameRules.ACTIVE))`
  - L56 `new WorldThreadingManager(...)`
  - L62-70 `multiThreadWorldLoop(...)`; L68 reads `ACTIVE == (worldThreadingManager == null)` per tick; L69 calls `replaceWorldThreadingManager()`.
  - L72 `syncDebugFlag`
  - L74-76 `worldThreadingManager == null` returns `getAllLevels()`.
  - L38-46 `worldthreader$onLevelAddedOrRemoved`: terminate + null.
- `src/main/java/no2/worldthreader/common/thread/WorldThreadingManager.java`
  - L61-62 constructor calls `WorldThreaderMod.initializeBeforeThreading(server)`.
  - L71-82 creates/register threads, then starts after registration. 
- `src/main/java/no2/worldthreader/WorldThreaderMod.java`
  - L30-36 `initializeBeforeThreading`.
  - `ModGameRules.registerGameRules` called `onInitialize`.
- `src/main/java/no2/worldthreader/init/ModGameRules.java`
  - `ACTIVE = GameRuleBuilder.forBoolean(INITIAL_TRUE)...`; `INITIAL_TRUE=true`; id `worldthreader:active`.

**No startup config needed for `active`.** A saved world `worldthreader:active=false`
is readable at first `tickChildren`. Recommended interpretation of pasted
"If NOT: STOP AND ASK... config authoritative" is **not triggered**: value is
available early enough. No new `worldthreader.json`, no `activeAtStart`. 

## Real-crash evidence

- `c2me-crash-report.txt`: `crash-2026-12-06_12.56.09-server.txt`, `Exception
  ticking world`, `java.util.ConcurrentModificationException: Async ticking
  server chunk manager`, `c2me-fixes-general-threading-issues$onTick`. 
- `log-extracts.txt`: Worldthreader startup `active=true`; `DefaultDispatcher-
  worker-1` `Worldthreader Fix A` non-participant non-exclusive warning; `Ledger
  DatabaseManager`; `/gamerule worldthreader:active is now set to false`; first
  `ConcurrentModificationException`; second `Async entity unload`. 
- Source server `/mnt/p5/Server/minecraft/rop_privilege`, MC26.2, Worldthreader
  3.1.0, C2ME `0.4.2-alpha.0.52+26.2`, Ledger. **Not our change.** 

## Crash mechanism (inferred from source + evidence)

`multiThreadWorldLoop` per-tick check `ACTIVE == (worldThreadingManager == null)`
lets a runtime `active=false` `terminate()` + null and a runtime `active=true`
create a manager. `terminate` stays for shutdown + crash, but switching modes
mid-tick is unsafe. In real crash, `active=false` after async activity led to
`ConcurrentModificationException` in **C2ME** mixins; Worldthreader itself logged
`non-participant thread ... granting VANILLA non-exclusive access ... sees state
mid-tick`. **Cause tier: INFERRED, not verified.** No Fix A/B change. 

## Implementation plan (one commit per change)

1. **Red test first** `ActiveStartOnlyTest`.
2. Per-server `private Boolean activeAtStart` + `worldthreader$activeAtStart()`.
   `@Unique`, not static. 
3. `multiThreadWorldLoop` no longer `replaceWorldThreadingManager` based on live
   gamerule. If `!activeAtStart`, `return getAllLevels()`. If active, create
   manager once if null. 
4. `replaceWorldThreadingManager` uses `worldthreader$activeAtStart()`, not live.
5. `GameruleCommandMixin` `setRule`: if `gameRule == ModGameRules.ACTIVE`, after
   `GameRules.set`, send **one log line** + player chat. No mode change. 
6. Startup report prints effective mode + `savedGameruleDiffers`. 
7. `worldthreader$onLevelAddedOrRemoved`, `shutdownThreading`, crash `terminate`
   unchanged except not triggered by gamerule. Fix A/B untouched. 

## Preserved `terminate` callers

`worldthreader$onLevelAddedOrRemoved`, `shutdownThreading`, crash path. No new
locks.
