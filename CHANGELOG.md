Worldthreader 3.1.0 for 26.2.x is the first release for 26.2.
Please report any issues you encounter to the [issue tracker of worldthreader](https://github.com/2No2Name/worldthreader/issues). As worldthreader likely comes with massive mod compatibility issues, please do not report crashes and issues to other mods' issue trackers before confirming the issue without worldthreader.


## Changes
- Update to 26.2

## Fix B + Fix A (exclusive-access hang hardening; Minecraft 26.2 / Worldthreader 3.1.0)

- **Fix B (not hot path):** `terminate()`/`handleCrash` poison + release `yieldingLevels`,
  `reacquireLevels`, `threadWithExclusiveWorldAccess`, reset `threadsRequestingExclusiveWorldAccess`;
  parked threads wake and exit. No bounded-wait reclaim, no `synchronized` added, no auto-fallback.
- **Fix A (decision (b)):** only participants (world thread OR main server thread) may take exclusive
  access, and only via the six injected getters `getAllLevels`, `overworld`, `getPackRepository`,
  `getCommandStorage`, `getCustomBossEvents`, `getFunctions`. Non-participant -> vanilla
  non-exclusive; one rate-limited warning + caller stack. Scoreboard unchanged (+diagnostics).
- **Tradeoff:** non-participants may see mid-tick state; nothing auto-disabled.
- **No** gameplay change, no save-format change, no `worldthreader:active`/`worldthreader:debug`
  change, no `active=false` change, `worldthreader.mixins.json` 71 unchanged.

## Closeout (test-only + docs; Fix A/B untouched)
- `between-within-tick-barriers` 5x/dim **CLEAN_EXIT** (was harness-`HANG`); **H-01 disproven for that phase**.
- `Scoreboard$ScoreAccessMixin` 71/70 explained + forced-apply test; `active=false` proof test; log-appender noted; **STATIC_ANALYSIS.md**.
- tests **39/0**; build; jcstress (`@JCStressTest`=1, BUILD SUCCESSFUL); spotbugs; smoke. no `synchronized`/locks; no prod behavior change; no push; `plan.md`.

## Final round
- no Fix A/B; §1 partial (timeout); §3 real-server proof; injectable-sink test not added; counts. no push; `plan.md`.
