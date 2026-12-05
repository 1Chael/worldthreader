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
- **Step 3 (make hang logic testable): NOT STARTED.** No `common/thread` extraction yet; no
  deterministic interleaving tests yet.
- **Step 4 (watchdog): NOT STARTED.** No `lastProgressNanos`, no daemon watchdog, no
  `crash-reports` writer, no simulated-stall test.
- **Step 5 (fix confirmed hangs): NOT STARTED.** No hang PROVEN yet; candidates recorded in
  `HANG_AUDIT.md`. No `synchronized`/exclusive-access changes made this session.
- **Step 6 (static-analysis triage): NOT STARTED (partially wired).** ErrorProne + SpotBugs added
  non-blocking; `spotbugsMain` runs in `build` (exit code 1, `ignoreFailures`); **no
  `STATIC_ANALYSIS.md`, no triage, no committed baseline counts** yet. 100 ErrorProne warnings
  observed; log `/tmp/opencode/errorprone.log`.
- **Step 7 (shared-state sweep): NOT STARTED.** R-05/R-07..R-10/R-14 not re-triaged; §7 gap list
  in `RISK_REGISTER.md` still stale (flagged).
- **Step 8 (hardening + CI): NOT STARTED.** No stress test, no `jcstress`/`spotbugsMain`
  reporting-only CI, `CHANGELOG.md` not updated for fixes.

## Five confirmed defects (baseline, verified)

R-04 `d457fe5`; R-02 `952b287`; R-01 `232a8a6`; R-03 `6efdf20`; R-06 `3b58452`; plus per-server
debug `bc5647d`. `docs/audit/FINDINGS.md`.

## Last commits

`fd13dd2 docs: hang audit inventory + Step 2 analysis, PROGRESS`;
`0c40686 build: add ErrorProne and SpotBugs (non-blocking)`;
`bc5647d fix: make the debug flag per server`; `3b58452` R-06; `6efdf20` R-03; `232a8a6` R-01;
`952b287` R-02; `d457fe5` R-04.

## Next

Step 3 + Step 4 (extract barrier/phase/exclusive-access into `common/thread` pure classes; add
watchdog), then Step 5 for STATIC/PROVEN hang candidates, then Step 6 `STATIC_ANALYSIS.md`, then
Step 7, then Step 8. No stop-and-ask trigger hit in Step 0–2.
