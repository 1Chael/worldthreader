# 4C-1 predictions (written before running the matrix)

For each case: predicted CLEAN_EXIT / HANG / PARTIAL and why, referencing `delegateCrash`,
`handleCrash`, `forceTermination`, and `yieldingLevels`/`reacquireLevels`. Non-main world thread
throws; one-shot; >=3 dimensions.

| case | predicted | why |
|---|---|---|
| CONTROL-A no injection | CLEAN_EXIT | normal `/stop`; `terminate()` `forceTermination`. |
| CONTROL-B inject-hang | HANG | parked forever in one world thread; phaser unarrived; watchdog must name it. |
| before-first-barrier | HANG | injection before `tickBarrier()`; not in `tickThreaded` try; **no** `delegateCrash`/`handleCrash`/`forceTermination`; other parties blocked. (H-01) |
| before-within-tick | CLEAN_EXIT *or* HANG | inside `tickThreaded` try → `delegateCrash`→`handleCrash`→`forceTermination`; but first `withinTickBarrier` skipped. `forceTermination` should wake. **surprise if HANG.** |
| between-within-tick-barriers | CLEAN_EXIT *or* HANG | after first `withinTickBarrier`, inside try → `delegateCrash`; remaining `withinTickBarrier`s skipped; `forceTermination`. **surprise if HANG.** |
| in-swap-start | HANG | `swapOnMultithreadTickStart` outside `tickThreaded` try; **no** `delegateCrash`; ownership not swapped; no `forceTermination`; second `tickBarrier` not reached. (H-01) |
| in-swap-end | HANG | `swapOnMultithreadTickEnd` after `tickThreaded`, outside try; no `delegateCrash`; ownership not restored; second `tickBarrier` not reached. (H-01) |
| in-exclusive-access | HANG | `waitForExclusiveWorldAccess` in `barrier()` not in `finally`/try-for-catch; no `tryGiveAway…`; semaphore not released; `forceTermination` not called. (H-02a/H-02b) |
| in-release-level | HANG | `releaseLevel` in `barrier()`; no `finally`; no `forceTermination`; no permit released. (H-01/H-02b) |
| in-reacquire-level | HANG | after `awaitAdvance`, `reacquireLevel`; no `finally`; `acquireUninterruptibly`/`IllegalCallerException`; no `forceTermination`. (H-01/R-14) |
| in-swap-start-nether | HANG | as in-swap-start on `minecraft:the_nether` thread; owner/main-dimension asymmetry. |
| in-swap-start-overworld | HANG | as in-swap-start on `minecraft:overworld`; main world thread vs main thread. |
| in-release-level-while-exclusive | HANG | injection + another thread parked in `waitForExclusiveWorldAccess`; `handleCrash` doesn't release `yieldingLevels`/`reacquireLevels`. (H-02b) |
| /stop during waitForExclusiveWorldAccess | HANG *or* CLEAN_EXIT | `terminate` `forceTermination` phasers only; `acquireUninterruptibly` not woken; `stopServer` doesn't release semaphores. (H-06/R-14) |
| /reload stressed tick | UNKNOWN | `replaceWorldThreadingManager` `terminate` + new; `worldThreadingManager=null`. (H-06/R-08) |
| /datapack disable during tick | UNKNOWN | similar. |
| teleport storm | UNKNOWN *or* CLEAN_EXIT | R-02 `TeleportInbox` concurrent; `recoverFailedTeleports`. |
| save-all flush + injection | UNKNOWN | `terminate`/save interplay. |

**Prediction source:** `ServerWorldTicking.tickThreaded` try/catch + `delegateCrash`→`handleCrash`
(`forceTermination` phasers only; no semaphore release/reset), `runWorldThread` no outer try,
`swapOnMultithreadTickStart/End` outside `tickThreaded`, `barrier()` no `finally`, H-01/H-02.
