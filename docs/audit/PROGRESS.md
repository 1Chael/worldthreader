# Worldthreader concurrency hardening — progress

Tracked after every commit. `port/26.2`, Minecraft 26.2, Java 25 release. **Do not push.**
`plan.md` untouched. Evidence tiers for findings in `FINDINGS.md`: PROVEN / STATIC / SUSPECTED /
UNVERIFIED.

## Status

- **Step 0 (baseline): DONE.** `./gradlew build --no-daemon` EXIT 0 (incl. `spotbugsMain` etc.
  `ignoreFailures`); `./gradlew test --rerun` 18/0/0; `./gradlew jcstress` 16/16, no interesting/
  failed/error; `scripts/smoke-server.sh` OK + exit 0; 71 mixins. Uncommitted `build.gradle`
  static-analysis block committed as `0c40686 build: add ErrorProne and SpotBugs (non-blocking)`.
- **Step 1 (freeze inventory): DONE.** `docs/audit/HANG_AUDIT.md`. `rg` over `src/main` plus
  `javap -p -c` on 26.2 `BlockableEventLoop`, `ServerChunkCache`, `MinecraftServer`.
- **Step 2 (analysis): DONE (documented).** Step-2 a–j answers with evidence in `HANG_AUDIT.md`;
  classifications assigned; many items UNVERIFIED/SUSPECTED pending Step 3/5 repro.
- **4A bookkeeping: DONE.** H-01..H-14 in `FINDINGS.md`; ranking above.
- **4B watchdog: DONE.** `WorldThreadProgress` + `StallWatchdog` (`c747796`); report-only; `StallWatchdogTest`; smoke silent; no benchmark; overhead UNVERIFIED (no allocation; volatile writes; multiple `touch`/tick; no benchmark). `lastProgressNanos`, daemon watchdog, `crash-reports/worldthreader-stall-*`, simulated-stall test all present.
- **4C-0 probe hardened; 4C-1 partially run.** `FaultInjection` `static final ENABLED`, `inject-hang`, test-only; `scripts/hang-probe.sh` rewritten (server-JVM-only props, `JAVA_TOOL_OPTIONS` unset for helpers, trap, controls, `in-swap-end`, `before-within-tick`, `CLEAN_EXIT/HANG/PARTIAL`, `jcmd`×3, evidence, `pkill KnotServer`); `PREDICTIONS.md`. `FaultInjectionTest`. `9a85a1c`. Raw matrix output captured (see `docs/audit/evidence/` + `hang-probe-results.csv`). **CONTROL-A (clean stop) still not reproducing `CLEAN_EXIT` in this environment; controls not validated => results NOT yet used to promote findings.** `before-within-tick` observed `CLEAN_EXIT`; other injected cases `HANG`. No PROVEN promotion.
- **Item (d) isSameThread: ANALYZED, not PROVEN.** `docs/audit/IS_SAME_THREAD_AUDIT.md`.
- **Step 3: NOT STARTED.**
- **Step 5 (fix confirmed hangs): IN PROGRESS.**
  - **Fix B `5e8aafa`.** `WorldThreadingManager.terminate()` + `handleCrash()` call `releaseOrPoisonExclusiveAccess()`: poison flag, `threadsRequestingExclusiveWorldAccess=0`, clear `threadWithExclusiveWorldAccess`, reset ownership, release `yieldingLevels`+`reacquireLevels`, `forceTermination`; wake `acquireUninterruptibly`, no bounded reclaim, not hot path, **no `synchronized` added** (existing `synchronized handleCrash` unchanged). Parked threads wake/exit. `ExclusiveAccess` no-Minecraft-type protocol extracted (faithful); its `terminate()` implements Fix B. `@AfterEach terminate` test hygiene. **production `WorldThreadingManager` rewired `a320c61`**: implements `ExclusiveAccess.Ownership`, delegates protocol to extracted `ExclusiveAccess`, test fails if delegation removed.
  - **Fix A `f003088`, decision (b).** Scope **only six injected getters** `getAllLevels`/`overworld`/`getPackRepository`/`getCommandStorage`/`getCustomBossEvents`/`getFunctions` (`getLevel` already non-world-safe). Pure **`ExclusiveAccessPolicy`** participant = world thread OR main server thread; non-participant (`DefaultDispatcher-*`, other pools, C2ME/worker) -> **vanilla non-exclusive**; participant -> exactly today's calls. `WorldThreadingManager.isParticipant`. One rate-limited warning per distinct caller + caller stack; acquisition stack recorded. **Scoreboard NOT routed through policy.** `ExclusiveAccess` core UNCHANGED; scoreboard UNCHANGED. **Tradeoff:** non-participants get vanilla non-exclusive reads -> may see mid-tick state; if a real mod needs exclusivity, the warning log shows it. (also in `HANG_AUDIT.md` + `CHANGELOG.md`.)
  - **Scoreboard diagnostics `7e35523`.** `ensureExclusiveScoreboardAccess` UNCHANGED behavior; non-participant scoreboard acquisition -> one rate-limited warning + caller stack + acquisition stack for stall report. `PlayerTeamMixin.worldthreader$crashIfNoExclusiveScoreboardAccess` NOT rewritten; no hang->exception. `StallWatchdog` + `exclusive-access holder is not a participant...-> leaked lease` + acquisition stack; report-only.
  - **`external-exclusive` probe `a54327f`,`480bf45`.** test-only `FaultInjection` `external-exclusive*` spawns `DefaultDispatcher-test`, calls once (`getAllLevels`/`getFunctions`/`overworld`), idles. probe registered. Single local run `CLEAN_EXIT`, no `worldthreader-stall`, **BUT `ready=0`,`exitcode=143`, no Fix-A warning captured, stale crash files copied, NOT 5x, NOT counted, pre-fix HANG not re-verified**; probes otherwise unrepaired (CONTROL-A/B etc prior partial); `PARTIAL` not counted.
  - Verification: `./gradlew build` BUILD SUCCESSFUL; **tests 28/0**; `jcstress` BUILD SUCCESSFUL; `scripts/smoke-server.sh` OK. `worldthreader.mixins.json` **71** unchanged; `worldthreader-compat.json` unchanged; `worldthreader:active`/`worldthreader:debug` unchanged; `worldthreader:active=false` unchanged; no save/gameplay change; no new lock/`synchronized`; no hot-path exclusive; no push; `plan.md` untouched. Disk hit `No space left on device`; freed own `build/`+`~/.gradle/daemon`. **probe `external-exclusive` 5/5 NOT verified; `CONTROL-A` original-script 5/5 + `between-within-tick-barriers` 5x NOT done.**
  - **PROVEN hang** evidence `docs/audit/evidence/real-freeze-rop/` + `ANALYSIS.md`. Idle `DefaultDispatcher-worker-5` exclusive holder; `threadsRequestingExclusiveWorldAccess=1`, `yieldingLevels=0`, `reacquireLevels=0`; `worldthreader_minecraft:overworld.reacquireLevel`, `withinTickBarrier`, `tickBarrier`; `tickBarrier registered=4 arrived=1`, `withinTickBarrier registered=3 arrived=2`; `findDeadlockedThreads=none`; no `handleCrash`. **STATIC mechanism; trigger mod UNVERIFIED.** no `synchronized`/new lock. candidates in `HANG_AUDIT.md`.
- **Step 5 (fix confirmed hangs): (original line, see above) NOT STARTED. **PROVEN hang** on real 26.2 server `/mnt/p5/Server/minecraft/rop_privilege/logs/latest.log`; evidence `docs/audit/evidence/real-freeze-rop/` + `ANALYSIS.md`. Idle `DefaultDispatcher-worker-5` exclusive holder; `threadsRequestingExclusiveWorldAccess=1`, `yieldingLevels=0`, `reacquireLevels=0`; `worldthreader_minecraft:overworld.reacquireLevel`, `withinTickBarrier`, `tickBarrier`; `tickBarrier registered=4 arrived=1`, `withinTickBarrier registered=3 arrived=2`; `findDeadlockedThreads=none`; no `handleCrash`. **STATIC mechanism; trigger mod UNVERIFIED.** Fix A/B proposed; no fix applied in evidence step. no `synchronized`/new lock. candidates in `HANG_AUDIT.md`.
- **Step 6 (static-analysis triage): NOT STARTED (partially wired).** ErrorProne + SpotBugs added
  non-blocking; `spotbugsMain` runs in `build` (exit code 1, `ignoreFailures`); **no
  `STATIC_ANALYSIS.md`, no triage, no committed baseline counts** yet. 100 ErrorProne warnings
  observed; log `/tmp/opencode/errorprone.log`.
- **Step 7 (shared-state sweep): NOT STARTED.** R-05/R-07..R-10/R-14 not re-triaged; §7 gap list
  in `RISK_REGISTER.md` still stale (flagged).
- **Step 8 (hardening + CI): NOT STARTED.** No stress test, no `jcstress`/`spotbugsMain`
  reporting-only CI, `CHANGELOG.md` not updated for fixes.

## Ranking (4A) — likelihood-of-freeze × confidence; none PROVEN yet

1. **H-01** barrier/phaser release not in `finally`; `swapOnMultithreadTickStart/End` outside try; `tickBarrier()` not wrapped; `releaseLevel`/`reacquireLevel` not `finally` → total freeze. STATIC.
2. **H-02a** two-way `waitForExclusiveWorldAccess` cycle; no global ordering; release only at safe points; holder may not reach safe point. STATIC/SUSPECTED.
3. **H-02b** `handleCrash`/`terminate` don't release `yieldingLevels`/`reacquireLevels`, don't reset `threadsRequestingExclusiveWorldAccess`, `forceTermination` only `Phaser`; parked threads can't wake. STATIC + R-14.
4. H-06 `terminate`/`handleCrash` while in `barrier`/exclusive; `worldThreadingManager=null`; `/stop`,`/reload`,crash,player-disconnect. SUSPECTED + R-08/R-14.
5. H-03 `exclusive_world_access` injects `waitForExclusiveWorldAccess` into `getAllLevels/getLevel/…`, reentrant/crash UNVERIFIED. SUSPECTED.
6. H-04 `isSameThread` vs swapped `mainThread`/`Level.thread`. UNVERIFIED. (see Item-d analysis)
7. H-05 vanilla `managedBlock`+chunk futures+`MainThreadExecutor`. UNVERIFIED. (H-04⇆H-05)
8. H-07 non-volatile visibility R-05. SUSPECTED.
9. H-08 ThreadLocal cleanup. SUSPECTED.
10. H-02 unbounded waits generally / R-14. UNBOUNDED-WAIT.
11. H-13, H-14. UNVERIFIED.
12. H-10, H-12, H-11, H-09(fixed), SAFE-ish.

**Confirmed prompt top-three:** H-01, two-way exclusive-access cycle (H-02a), handleCrash not releasing `yieldingLevels`/`reacquireLevels` (H-02b). 

## Order (revised per 4A→4C→3→5)

4A bookkeeping `4eae37e` → 4B watchdog `c747796` → 4C hang-probe (infra `acf147f`, **not run**) → Step 3 extract (only PROVEN/STATIC) → Step 5 fix. 

## Five confirmed defects (baseline, verified)

R-04 `d457fe5`; R-02 `952b287`; R-01 `232a8a6`; R-03 `6efdf20`; R-06 `3b58452`; plus per-server
debug `bc5647d`. `docs/audit/FINDINGS.md`.

## Last commits

`acf147f` 4C infra + item-d; `c747796` 4B watchdog; `4eae37e` 4A; `fd783a7`; `fd13dd2 docs: hang audit inventory + Step 2 analysis, PROGRESS`;
`0c40686 build: add ErrorProne and SpotBugs (non-blocking)`;
`bc5647d fix: make the debug flag per server`; `3b58452` R-06; `6efdf20` R-03; `232a8a6` R-01;
`952b287` R-02; `d457fe5` R-04.

## Next

Re-run `scripts/hang-probe.sh` with validated CONTROL-A; produce predicted-vs-actual table; promote PROVEN; then Step 3 (only PROVEN/STATIC); Step 5; Step 6 `STATIC_ANALYSIS.md`; Step 7; Step 8. No stop-and-ask trigger hit.

## Reduce mod conflicts task (Claude plan) — in progress

- Step 1 `MIXIN_CONFLICT_SURFACE.md` DONE (`fa95e3c`): 71 mixins scanned; target/injection/priority/require + risk. 26.2 jar. 
- Step 2 started: `ScoreMixin.pack` `@Overwrite`→`@ModifyReturnValue` (`1cd2232`), R-04 test 22/0/0 + smoke. 
- `@Redirect`→`@WrapOperation`, `@Overwrite`→`@WrapMethod`, `require=0`, `worldthreader-compat.json`/`IMixinConfigPlugin`, `active=false` no-mutation test, `worldthreader$`, startup risky-mod report, `worldthreader-stall`, `Lithium+optimizer` smoke, compatibility matrix — NOT completed. `worldthreader-compat.json` not created. `watchdog` not wired to risky-mod list. `active=false` not fully verified. 
- Pause hang-probe. 

## Round 2 continued

- `ScoreMixin` handler `worldthreader$pack` (`b0fb0ec`). 
- `smoke-server.sh` picks free port + kills leftovers (`b0fb0ec`). 
- build+tests 22/0/0 + jcstress 16/16 + smoke OK. 
- `WorldThreaderMixinPlugin` + `config/worldthreader-compat.json` `disabledMixinGroups`, unknown warn, no auto-disable; `activePlugin`, `mixinApplyErrors`, `postApply` (`68173c7`). 
- `StartupCompatReport` read-only log + `logs/worldthreader-startup.txt`; minecraft/wt + active/debug + riskyMods + riskyLoaded + minecraftDependencyMismatch + mixin apply; `SERVER_STARTED`. Smoke produced report (`active=true`, no risky, no mismatch, no apply errors, applied=67/71). 
- NOT completed: `safety-critical` column; `@Redirect→@WrapOperation`, `@Overwrite→@WrapMethod`, `require=0`; `active=false` no-mutation test; watchdog risky-mod list; version-mismatch unit test; `mixin export diff`; compatibility matrix `Lithium+other optimizer`; resume CONTROL-A 5/5 + `between-within-tick-barriers` (noted next). 


## Closeout round (test-only + docs; Fix A/B untouched)

- **§1 `between-within-tick-barriers` 5x/dim** `minecraft:the_nether`/`minecraft:overworld`/`minecraft:the_end` → **5/5 CLEAN_EXIT ready=1 `fired`, no stall** (was `HANG`); **`H-01` DISPROVEN for `between-within-tick-barriers`**; saving mechanism `delegateCrash`+`tryGiveAway`+`handleCrash`→**Fix B**. 
- **§5 remaining 4C** `before-first-barrier`/`in-swap-start`/`in-swap-end`/`in-exclusive-access`/`in-release-level`/`in-reacquire-level` **HANG**, `before-within-tick` **CLEAN_EXIT** (not 5x; not re-classified; older evidence superseded). 
- **§3 71 vs 70.** `worldthreader.mixins.json` **71**. one not applied: **`no2.worldthreader.mixin.threadsafe_scoreboard.atomic_arithmetic.Scoreboard$ScoreAccessMixin`** `@Mixin(targets="net/minecraft/world/scores/Scoreboard$1")` (`Scoreboard$1`); `applied=70`,`skipped=0`,`failed=0`,`mixinApplyErrors=[]`. **Classification `not-yet-loaded`/`not-yet-applied-in-probed-run`, NOT silent failure, NOT gated/disabled** (`disabledMixinGroups=[]`, no `shouldApplyMixin` false, packaged in jar; real-run `worldthreaderMixinsNotYetLoadedOrMissing`). `recordMixinApplyError`. **forced-failure test `WorldThreaderMixinPluginTest`.**
- **§2 `WorldThreaderMixinPluginTest`.** (separate log-appender test NOT added; slf4j-simple no appender; real `Worldthreader Fix A` WARN proof.)
- **§4 `ActiveFalseProofTest`.** `worldthreader:active=false`→`worldthreadingManager=null`, no world threads, `isTickMultithreaded=false`, no acquire, `safePoint` null, scoreboard no-op; `active`/`debug` unchanged. (`Level.thread`/`ServerChunkCache.mainThread` vanilla implied; not runtime-asserted.)
- **§6 `STATIC_ANALYSIS.md`.** errorprone + SpotBugs + stress + CI.
- **§5 smoke HEAD vs `6755328`.** both `OK`, `Done`, `overworld`+`the_nether`+`the_end`, 0 `ERROR`. 
- **§7 counts:** unit **39 tests / 0 failures / 0 errors**; `./gradlew build` BUILD SUCCESSFUL; **`jcstress` `cleanJcstress jcstress` BUILD SUCCESSFUL, `@JCStressTest`=1** (`EntityReferenceCacheJcStress`; **not re-counting 16**); `spotbugsMain` BUILD SUCCESSFUL; smoke OK. no Fix A/B change; no push; `plan.md`.


## FINAL ROUND

- §1 re-run HANG cases: full 6-case x2-dim x5 matrix **timed out (500s)**; `before-first-barrier` `HANG` partial; `ready=1`+`fired` contract; **not all re-classified**; `between-within-tick-barriers` 5x/dim clean; other 4C not 5x. no extra §2 fixes applied (Fix A/B untouched). 
- §3 Fix A warning test: **`Worldthreader Fix A` real-server proof + `FixA_warn_lines=1`**; my `@Unique`/static `worldthreader$warnSink` + `worldthreader$warnNonParticipant` attempts broke **Mixin transformation of `MinecraftServer`**, reverted. **Injectable-sink/`System.err` test NOT added; slf4j-simple.** 
- §4 counts. 
