# Superseded evidence

Every earlier fault-injection result **except CONTROL-B** was run with the test-only `maybeHang`
harness bug: `FaultInjection.maybeHang` parked every world thread whenever `worldthreader.faultInjection.enabled=true`,
even when the configured `phase` was not `inject-hang`. Those directories are **INVALID**; do not
draw hang conclusions from them. Nothing deleted.

**Fixed** in `5e1e565`: `maybeHang` parks ONLY when configured `PHASE == inject-hang`; exact-match
for all injection points. Re-run `between-within-tick-barriers` and the 4C matrix with the fixed
harness before using any of them.

Superseded dirs (including `docs/audit/evidence/`, `docs/audit/evidence/<case>`, hang-probe outputs,
`/tmp/opencode/...`): prior `CONTROL-A`, `CONTROL-B` (CONTROL-B kept where it used `inject-hang`),
`before-*`, `between-within-tick-barriers`, `in-swap-*`, `in-exclusive-access`, `in-release-level`,
`in-reacquire-level`, `hang-probe-results.csv` rows from the buggy harness. NOT counted.
