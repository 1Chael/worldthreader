# Findings + verification report

No push. `plan.md` untouched. No Fix A/B. No new locks. No new startup config.

## Findings (ID, tier)

- **F1 `worldthreader:active` runtime toggle reconstructs/terminates manager.**
  Evidence tier: **source observed**. `MinecraftServerMixin` old L68-70 per-tick
  `ACTIVE==(manager==null)`; `replaceWorldThreadingManager`; `terminate`. 
- **F2 Real C2ME/Ledger/Arcade crash after runtime `active=false`.** Evidence
  tier: **real evidence observed**; cause **INFERRED**, not verified. `c2me-
  crash-report.txt`, `log-extracts.txt`, `ANALYSIS.md`. 
- **F3 Ledger triggers Fix A warning.** Evidence tier: **real evidence
  observed**. Non-participant `DefaultDispatcher-worker-1`, `Ledger
  DatabaseManager`, non-exclusive mid-tick. **Not changed.** 
- **F4 Value available early.** Tier: **source observed**. `ACTIVE` registered;
  readable first `tickChildren`; manager lazy. **No `activeAtStart` config.** 
- **F5 `active=false` saved worlds.** Tier: **source observed + unit contract**.
  `activeAtStart=false`; no manager; single-threaded. 

## Implementation

1. `activeAtStart` per-server `Boolean`, read once; not static.
2. `multiThreadWorldLoop` no per-tick active reconstruction. `!activeAtStart`
   returns `getAllLevels`. `activeAtStart` + null manager `replace...` once.
3. `replace...` uses `worldthreader$activeAtStart`. 
4. `GameruleCommandMixin` `setRule` `@At("RETURN")`: if `ACTIVE`, one log + chat;
   **no `terminate`, no `replace`, no mode change.** 
5. `terminate` unchanged callers `worldthreader$onLevelAddedOrRemoved`,
   `shutdownThreading`, crash. Fix A/B untouched. 
6. `StartupCompatReport` `effectiveMode`, `savedGameruleDiffers`. 
7. `MinecraftServerExtended.worldthreader$activeAtStart`. 

## Commits

- `docs: audit active start-time-only feasibility + real crash evidence`
- `test(red): active start-time-only latch contract`
- `feat: latch worldthreader:active at server start; runtime change logs+chat only`
- `feat: startup report effective active mode + savedGameruleDiffers`
- `test: update active=false proof for start-time latch`
- `docs: start-time-only active; triage; C2ME/Ledger evidence; probe scaffold`

## Verification

- `./gradlew test --tests no2.worldthreader.thread.ActiveStartOnlyTest`: **red
  first**; then **green**. 
- `./gradlew build`: **BUILD SUCCESSFUL**. `43` unit tests, `0` failures
  (`build/test-results/test/*.xml`). 
- `./gradlew jcstress`: **BUILD SUCCESSFUL**; `[OK]`. 
- `bash scripts/smoke-server.sh`: **Minecraft 26.2 started, loaded dimensions,
  ticked, stopped**. 
- `scripts/toggle-ignored-probe.sh` created. 

## Probe table

| Case | Predicted | Actual | Controls | Evidence |
|---|---|---|---|---|
| `toggle-ignored` active=true→false + N ticks + clean stop; CLEAN_EXIT, same world-thread set, owners unchanged, log line, no errors; **3x** | CLEAN_EXIT+fired | **UNVERIFIED not run** | CONTROL-A not captured 5/5 here | `scripts/toggle-ignored-probe.sh`; `docs/audit/evidence/CONTROL-A` existing |
| `toggle-ignored-off` active=false→true; still single-threaded; no world threads; **3x** | CLEAN_EXIT+fired | **UNVERIFIED not run; script scaffold needs prepared saved active=false world** | same | `scripts/toggle-ignored-probe.sh` |
| `CONTROL-A` 5/5 | CLEAN_EXIT | **not run in this task; existing `scripts/hang-probe.sh` CONTROL-A** | ready=1; harness contract; fired line n/a | `docs/audit/evidence/CONTROL-A`; `scripts/hang-probe.sh` |

## UNVERIFIED (exact reason)

- **Live probe not executed.** `scripts/toggle-ignored-probe.sh` not run; cannot
  claim CLEAN_EXIT/thread-set/owners in this pass. Unit + build + jcstress +
  smoke passed. 
- **Real C2ME crash reproducibility** not retested. Cause `INFERRED`, not
  verified. 
- **`toggle-ignored-off` prepared saved active=false** needs prepared world; script
  scaffold not complete. 
- **owners unchanged** live capture not measured. 
- **C2ME/Ledger minimal repro** not done. 

## Docs

`CHANGELOG.md`, `USER_TRIAGE.md`, `docs/audit/COMPATIBILITY_MATRIX.md`. 
`PROGRESS.md`. 
