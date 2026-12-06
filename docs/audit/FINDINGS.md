# FINDINGS

## Startup NPE regression from `a320c61`

- **CONFIRMED source + real `evidence.log`.** `WorldThreadingManager` called
  `worldThreadSet.startAll()` before `exclusiveAccess` assigned; world thread
  `tickBarrier` → `tryGiveAwayExclusiveWorldAccess` NPE `this.exclusiveAccess
  is null`. 3/3 world threads + watchdog crash. 
- `a320c61` delegated exclusive protocol to `ExclusiveAccess`. 
- **Why missed:** `a320c61` verified with short 5s smoke + probes; construction
  races need startup stress. `ExclusiveAccessPolicyTest` policy, not construction
  order. 
- **Fix:** assign `exclusiveAccess` + all fields before `startAll`; `startAll`
  last; `startWatchdog` before; `ExclusiveAccess` no callback in constructor;
  `this` escapes only before threads start. 
- **Watchdog:** world `setUncaughtExceptionHandler` logs + `handleCrash`. 
- **Red test:** `WorldThreadingStartupRaceTest` 10000 reps fails HEAD. 
- **Probe:** `scripts/startup-stress-probe.sh`, `slow-construct` 50ms,
  3+ dims. **Before 3/3 fail; after 20/20 CLEAN.** 
- No Fix A/B; no new locks; no `active` change. 

## `/spawn` `/warp` `/home`
Separate **UNVERIFIED** issue. Do not start until startup NPE committed. 
