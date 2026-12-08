# Audit progress checkpoint

Current `port/26.2`, Worldthreader 3.1.0 MC26.2. No push. `plan.md`. 

## Known open items
- **Six paused cases** (not verified; not fixed): `in-swap-start`, `in-swap-end`, `in-exclusive-access`, `in-release-level`, `in-reacquire-level`, `between-within-tick-barriers` variant. 
- **R-05** per-dimension thread count + per-dimension scheduling. 
- **R-07..R-10** shared-state deeper verification + residual mod conflicts. 
- **R-11..R-13** paused reliability/probes + bounded-wait follow-up. 
- Non-participant threads (e.g. Ledger) see mid-tick; Fix A not expanding. 
- DimThreads reforks not tested on MC26.2; S8 + perf not run.

## `EntityReferenceCache.snapshot()` hotfix
- CONFIRMED NPE regression R-03 `6efdf20`; `<init>*`; all construction paths; cache null rejection; vanilla non-null fallback; checkCrossDimensionAccess containment.
- Red tests verified on `HEAD`; full test suite **74/0**; corrected containment tests + targeted suite green. **Full `build`, jcstress, smoke, startup stress, `CONTROL-A`: NOT run / stopped**; full-build attempt killed. No Fix A/B; no new locks; no push; `plan.md`.

## `/worldthreader`, per-dimension stats, config replacement
- Command `/worldthreader info|active|debug|stats|stats reset|stats <dimension>|watchdog|help`, op2, suggestions, snapshots, inactive.
- `DimensionStats` + `RollingWindow` + renderer; per-dim compute/barrier/exclusive + p95/EWMA + main; 1200 + totals; reset.
- `WorldThreaderConfig` `config/worldthreader.json`; `activeAtStart`, `debug`, `boundedWaitSeconds`, `watchdogThresholdSeconds`; legacy `worldthreader:active` migration only; `worldthreader:active` read-only registration (conditional); `worldthreader:debug`, `worldthreader:bounded_wait_seconds` removed.

### Verification and migration
- `./gradlew clean build`; `cleanJcstress jcstress`; smoke (3 dimensions); startup stress **1**; **88 test-METHODS / 0 / 0**.
- `DimensionStats.recordTick` measured **32 ns/op, 0 allocated bytes/op** (100k ops after warmup); `RollingWindow.add` **0 bytes/op**; full 3-dim baseline overhead + `%` **UNVERIFIED**, so no `stats on` fallback invoked.
- Real headless active=true: 3 `RUNNING`, `stats` 3 rows; active=false: inactive + no world threads; `active` saved next-start not running; `debug` live + saved; `CLEAN_EXIT`. `stats reset` unit + command registered; reset output headless **UNVERIFIED** in ad-hoc probe.
- Legacy `active=false` (i.e. saved `worldthreader:active=false`) `WorldThreaderConfig.read(missing, false)` unit tested; saved `worldthreader:active` read only when no new config. Actual old-world restart `UNVERIFIED`. `worldthreader:debug`, `worldthreader:bounded_wait_seconds` removed. Legacy `worldthreader:active` registered read-only migration.
- `CONTROL-A` **not run / stopped**; stress **not 20×**; no push. Commits `095e1e6`, `3e6ee5b`, `37e6819`, `f419d4d` + docs.
- **UNVERIFIED:** full per-tick baseline overhead + `%`, exact `stats reset` headless output in ad-hoc probe, actual old-world `worldthreader:active=false` restart, production bisect, other mods, full hang matrix, `CONTROL-A`, jcstress per-test iteration count.
