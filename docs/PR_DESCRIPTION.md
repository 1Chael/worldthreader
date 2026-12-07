# [EXPERIMENTAL / DRAFT] Concurrency, hang and diagnostics fixes for MC 26.2 (not production-stable)

## 1. Status
**EXPERIMENTAL, NOT STABLE.** Tested on one headless harness + one real modded server for limited time. No perf claims. No push/merge/publish beyond this draft fork PR.

## 2. Why
Real server froze: leaked exclusive-access lease from non-world thread; startup construction races; persistence. Ledger triggers Fix A. 

## 3. What changed

**A. Build/test infra:** JUnit; JCStress; CI; smoke; startup-stress; hang-probe helpers. `build.gradle`. No release. 
**B. Data-race fixes:** `R-04` scoreboard persistence + atomic score/teams; `R-02` teleport inbox; `R-01` `WorldThreadSet.startAll`; `R-03` entity reference; `R-06`; per-server debug. 
**C. Hang/freeze:** `Fix A` non-participant exclusive access; `Fix B` crash + poison + permits; `barrier` + run-loop `finally`; `release/reacquire`; bounded waits `worldthreader:bounded_wait_seconds` **60**; construction order; `exclusiveAccess` before `startAll`; uncaught handler. 
**D. Diagnostics:** `StallWatchdog` one line + full `worldthreader-stall-*.txt`; per-thread health; debug metrics; startup shorter. 
**E. Compatibility:** soft-failure `WorldThreaderMixinPlugin`; config; `ScoreMixin @ModifyReturnValue`. 
**F. Behavior change:** `worldthreader:active` read **once at server start**. Live change logs/reminds; restart. 
**G. Docs:** changelog/user triage; no private evidence. 

## 4. Behavior changes
- `worldthreader:active` start-time only. 
- Non-world threads (e.g. **Ledger**) get vanilla **non-exclusive** access; may see mid-tick. No exclusive for can't-reach release. Fix A warns per caller. 
- Bounded wait expiry writes report + existing `handleCrash`. 
- `worldthreader:debug` controls extra stacks/metrics; metrics `bounded_wait`. 
- New logs `logs/worldthreader-startup.txt`, `crash-reports/worldthreader-stall-*.txt`. 

## 5. Evidence
**Real freeze** `leaked exclusive-access lease from non-world thread`; Fix A caller + 3 injected getters. Before `3/3 hang`; after `15/15 clean`, `3 getters`. 
**Startup race** `exclusiveAccess` null; before `3/3 fail`; after `20/20 clean` `slow-construct`. 
**Red→green** unit tests. 
**Counts:** `clean build` + `jcstress` + smoke; **58 test methods**, `0` failures on this PR; `jcstress OK`. 

## 6. Not verified / known open
- `six paused fault-injection cases`; hang investigation paused. 
- `R-05`, `R-07..R-10`, `R-11..R-13`. 
- C2ME + large-modpack + real modded + scoreboard etc **partial only**. 
- No perf benchmark; no 26.3. 
- `71` declared vs `70` applied `Scoreboard$ScoreAccessMixin` not-yet-loaded; cause unverified. 
- Hang tests can require deterministic injection. 

## 7. Mod notes
**Ledger** triggers Fix A; proper fix in Ledger dispatch/read. **Essential Commands** separate `+wt1`, not in PR. 

## 8. How to test
```bash
./gradlew clean build
./gradlew jcstress
bash scripts/smoke-server.sh
RUNS=20 bash scripts/startup-stress-probe.sh
# hang probe (see scripts/hang-probe.sh); CONTROL-A, CONTROL-B, CONTROL-C
```
Stall file `crash-reports/worldthreader-stall-<timestamp>.txt`; one-line log `Worldthreader stall: <thread> no progress Ns, report: <path>`. 

## 9. Review guidance
Order A→G. Risky: `ExclusiveAccess`, `WorldThreadingManager.barrier`, bounded waits, dimension swap, scoreboard. `Fix A/B` not new. **Can split.** 

## 10. AI + checklist
Developed with AI coding agents; verified tests; reviewer shouldn't assume more. MIT kept. No private data. No hot-path new locks. No `plan.md`. No push/merge. 
