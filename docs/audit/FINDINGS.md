# Worldthreader — Findings

Per-defect record. Each confirmed defect has: reproduction, root cause, fix, regression test.
Ordering follows the approved plan: R-04, R-02, R-01, R-03, R-06.

---

## R-04 — `Score.pack()` persists raw fields, not the thread-safe mirrors

**Status:** fixed; regression tests pass.
**Evidence (26.2):** `javap -p -c` on
`minecraft-merged-deobf-26.2.jar`, class `net.minecraft.world.scores.Score`:

```
public Score$Packed pack();
   4: aload_0
   5: getfield  #19  // Field value:I
   8: aload_0
   9: getfield  #7   // Field locked:Z
  12: aload_0
  13: getfield  #33  // Field display:Lnet/minecraft/network/chat/Component;
  19: aload_0
  20: getfield  #41  // Field numberFormat:Lnet/minecraft/network/chat/numbers/NumberFormat;
```

`ScoreMixin` (`src/main/java/no2/worldthreader/mixin/threadsafe_scoreboard/ScoreMixin.java`)
keeps the original fields as shadows, writes the atomics in its `@Overwrite` accessors, and
does not touch `pack()`. Therefore `pack()` always reads the values captured at construction.

This confirms the 26.3 finding on the 26.2 jar; the risk register needs no correction for this
item.

**Reproduction / test:** `src/test/java/no2/worldthreader/scoreboard/ScorePersistenceTest.java`

- `packReadsTheThreadsafeAccessors()`: sets value 42, unlocks, sets display and number format
  through the patched accessors, then asserts `pack()` returns those values. Fails today
  (returns 0 / locked / empty).
- `scoreSurvivesSaveAndReload()`: builds the same state on a `Scoreboard`, takes the
  `ScoreboardSaveData.Packed` snapshot, encodes/decodes it with the real server codec
  (`ScoreboardSaveData.TYPE.codec()` + `NbtOps`), reloads into a fresh scoreboard, and compares
  value, lock state, display, and number format. This covers the write → save → reload path,
  not just in-memory reads.

**Root cause:** the thread-safe state lives only in the atomic mirrors; the persistence path
bypasses the accessors.

**Observed failure before the fix (26.2, `./gradlew test`):**

```
ScorePersistenceTest > packReadsTheThreadsafeAccessors() FAILED
  pack() must persist the atomic value ==> expected: <42> but was: <0>
ScorePersistenceTest > scoreSurvivesSaveAndReload() FAILED
  score value must survive save and reload ==> expected: <42> but was: <0>
```

**Fix:** overwrite `Score.pack()` in `ScoreMixin` using the atomic fields
(`atomicValue`, `atomicLocked`, `atomicDisplay`, `atomicNumberFormat`) and the verified
`Score.Packed(int, boolean, Optional<Component>, Optional<NumberFormat>)` constructor.
After the fix both tests pass.

**Rollback:** revert the `pack()` overwrite; the accessors stay thread-safe but persistence
returns to the buggy behavior.

---

## R-02 — Cross-dimension inbox value is a plain `ArrayList`

**Status:** pending.
**Evidence:** `mixin/dimension_change/ServerLevelMixin.java:32,51-53`; writers on different
source dimension threads (`departure/EntityMixin.java:145`,
`departure/ServerPlayerMixin.java:66`).

**Reproduction:** pending.
**Root cause:** pending.
**Fix:** pending.
**Regression test:** pending.

---

## R-01 — Threads start during thread-map construction

**Status:** pending.
**Evidence:** `common/thread/WorldThreadingManager.java:71-83`; thread body reads
`worldThreads` in `isWorldThread` (`:135-137`) from `tickBarrier()` (`:219`).

**Reproduction:** pending.
**Root cause:** pending.
**Fix:** pending.
**Regression test:** pending.

---

## R-03 — `EntityReference.entity` multi-writer lazy cache

**Status:** pending. Approved shape: atomic/VarHandle publication + revalidation
(not a per-dimension cache yet).
**Evidence:** `mixin/threading_compatibility/EntityReferenceMixin.java:23-24,47-75`.

**Reproduction:** pending (JCStress/Lincheck publication test).
**Root cause:** pending.
**Fix:** pending.
**Regression test:** pending.

---

## R-06 — No revalidation after exclusive access in cross-dimension lookup

**Status:** pending.
**Evidence:** `mixin/threading_compatibility/EntityReferenceMixin.java:34-39`, then vanilla
`getEntity(level, clazz)`.

**Reproduction:** pending.
**Root cause:** pending.
**Fix:** pending.
**Regression test:** pending.
