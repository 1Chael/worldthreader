# Audit progress checkpoint

Current `port/26.2`, Worldthreader 3.1.0 MC26.2. Pushed `fork/port/26.2`; no upstream. `plan.md`.

## Known open items
- **Six paused cases** (not verified; not fixed): `in-swap-start`, `in-swap-end`, `in-exclusive-access`, `in-release-level`, `in-reacquire-level`, `between-within-tick-barriers` variant. 
- **R-05** per-dimension thread count + per-dimension scheduling. 
- **R-07..R-10** shared-state deeper verification + residual mod conflicts. 
- **R-11..R-13** paused reliability/probes + bounded-wait follow-up. 
- Non-participant threads (e.g. Ledger) see mid-tick; Fix A not expanding. 
- DimThreads reforks not tested on MC26.2; S8 + perf not run.

## `EntityReferenceCache.snapshot()` hotfix
- CONFIRMED NPE regression R-03 `6efdf20`; `<init>*`; all construction paths; cache null rejection; vanilla non-null fallback; checkCrossDimensionAccess containment.
- Red tests verified on `HEAD`; full test suite **74/0**; corrected containment tests + targeted suite green. **Full `build`, jcstress, smoke, startup stress, `CONTROL-A`: NOT run / stopped**; full-build attempt killed. No Fix A/B; no new locks; pushed `fork/port/26.2`; no upstream; `plan.md`.
