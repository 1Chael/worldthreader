# Audit progress checkpoint

Current `port/26.2`, Worldthreader 3.1.0 MC26.2. No push. `plan.md`. 

## Known open items
- **Six paused cases** (not verified; not fixed): `in-swap-start`, `in-swap-end`, `in-exclusive-access`, `in-release-level`, `in-reacquire-level`, `between-within-tick-barriers` variant. 
- **R-05** per-dimension thread count + per-dimension scheduling. 
- **R-07..R-10** shared-state deeper verification + residual mod conflicts. 
- **R-11..R-13** paused reliability/probes + bounded-wait follow-up. 
- Non-participant threads (e.g. Ledger) see mid-tick; Fix A not expanding. 
- DimThreads reforks not tested on MC26.2; S8 + perf not run. 
