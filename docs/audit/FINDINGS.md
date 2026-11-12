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

**Status:** fixed; regression test passes.
**Evidence:** `mixin/dimension_change/ServerLevelMixin.java:32,51-53` (before the fix) declared a
`ConcurrentHashMap<ResourceKey<Level>, ArrayList<TeleportedEntityInfo>>`. Writers run on different
source dimension threads (`departure/EntityMixin.java:145`,
`departure/ServerPlayerMixin.java:66`), so two source threads can `add` to the same destination's
list concurrently during `WORLD_TICK`. The destination only drains in `RECEIVE_TELEPORTS`, after
the within-tick barrier, so the race is between the writers.

**Reproduction / test:** `src/test/java/no2/worldthreader/dimension_change/TeleportInboxTest.java`
runs 8 writer threads (160,000 teleports) against one destination inbox, then drains and asserts
no entry was lost or duplicated.

Observed failure with the original `ArrayList` value:

```
TeleportInboxTest > concurrentWritersDoNotLoseOrCorruptEntries() FAILED
  teleports were lost ==> expected: <160000> but was: <67157>
```

**Root cause:** `ConcurrentHashMap` protects the map, not the `ArrayList` value.

**Fix:** extracted the hand-off into `common/dimension_change/TeleportInbox.java` and replaced the
value with a `ConcurrentLinkedQueue` (lock-free MPSC). The per-source key still separates ordering
domains and only the destination thread drains; `drain` snapshots into an `ArrayList` for the
existing arrival loop. `ServerLevelMixin` now delegates to it. No `synchronized` is used.

**Rollback:** revert to the map-of-lists version; the test fails again.

---

## R-01 — Threads start during thread-map construction

**Status:** fixed; regression test passes.
**Evidence:** `common/thread/WorldThreadingManager.java:71-83` (before the fix) started each world
thread inside the loop that was still filling the non-thread-safe `fastutil` maps
`worldThreads` and `worldThreads2OwnedObjects`. The new thread immediately calls
`tickBarrier()` → `isWorldThread()` → `worldThreads.containsKey(...)`, and can also observe a
short `numberOfLevels()`.

**Reproduction / test:** `src/test/java/no2/worldthreader/thread/WorldThreadSetTest.java`.

The original race window is a construction-time scheduling race, so the test pins the
*structure* that removes it:
- `registrationDoesNotStartThreadsAndStartupPublishesTheCompleteSet()` asserts no registered thread
  is alive before `startAll()`, then asserts every thread observes the full set and its own
  membership.
- Reintroducing `thread.start()` in `register` (the old behavior) fails the test deterministically
  with `IllegalThreadStateException` from the subsequent `startAll()` and the `isAlive()` checks.
- `registrationAfterStartupFailsFast()` prevents late mutation of the published set.
- `lookupUsesTheThreadIdentity()` covers `isWorldThread`/`isWorldThreadOf`.

**Root cause:** registration and startup were interleaved; `Thread.start()` was the only
happens-before edge, but it happened before publication was complete.

**Fix:** extracted `common/thread/WorldThreadSet.java`. It builds both maps and the pending thread
list first, then `startAll()` publishes and starts them. `WorldThreadingManager` no longer holds
the mutable fastutil maps directly; the crash path uses `removeIf`/`forEach`/`isEmpty` on the set.

**Rollback:** revert to the two map fields and start inside the loop; the test fails again.

---

## R-03 — `EntityReference.entity` multi-writer lazy cache

**Status:** fixed; regression tests pass (JUnit stress + JCStress).
**Evidence:** `mixin/threading_compatibility/EntityReferenceMixin.java:47-75` (before the fix) read
`this.entity.right()`, called `storedEntity.isRemoved()`, and **wrote**
`this.entity = Either.left(...)` / `Either.right(...)` from whatever dimension thread called it.
The field is a plain `Either<UUID, StoredEntityType>` with no `volatile` and no atomic
publication. Two dimensions resolving the same cross-dimension reference can overwrite each
other's cache with a reference valid for the other dimension.

**Root cause:** a single lazily resolved cache is shared by all dimension threads and is read and
written through a plain field. The lazy write races with concurrent readers and writers, and the
cached entry is not revalidated after the (possibly blocking) UUID lookup.

**Fix (approved shape: atomic publication + revalidation, no per-dimension cache):**

- Extracted `common/mixin_support/EntityReferenceCache.java`. It holds the state in an
  `AtomicReference<Either<UUID, T>>`; every read is a `get()` and every publication a
  `compareAndSet` (or `set` for the constructor/vanilla refresh), so no plain-field race remains.
- `EntityReferenceMixin` seeds the mirror on construction and refreshes it after vanilla's
  `getEntity(UUIDLookup, Class)` writes its own field. `worldthreader$getEntitySameDimension`
  now only reads the mirror.
- Every returned/published entity is checked against the caller's dimension. A cached
  foreign-dimension entity is never returned, and a lookup result is revalidated after the
  lookup before it is published (the R-06 check-then-act window). A removed entity is dropped
  from the cache and re-resolved through the UUID.
- Debug/test seam: `EntityReferenceCache` is Minecraft-free apart from `UniquelyIdentifyable`,
  so the race can be tested without a real `Level`/`Entity`.

**Regression tests:**

- `src/test/java/no2/worldthreader/threading_compatibility/EntityReferenceCacheTest.java`
  - a cached foreign-dimension entity is never returned;
  - a removed entity is dropped and replaced through the lookup;
  - an entity that moved during the lookup is rejected and not published;
  - 20,000 rounds x 8 concurrent resolvers (two dimensions): no resolver ever observes a
    foreign entity, and every resolution is either the correct entity or `null`.
- `src/jcstress/java/no2/worldthreader/concurrent/EntityReferenceCacheJcStress.java`: a
  `@JCStressTest` with an overworld actor and a nether actor racing on the same publication.
  Run with `./gradlew jcstress --tests EntityReferenceCacheJcStress`. Local result: 16/16
  results passed, no interesting/failed/error tests.

**Rollback:** revert to the plain `entity` field and delete `EntityReferenceCache`; the JUnit
stress test then has no production path to exercise, and the data race returns.

---

## R-06 — No revalidation after exclusive access in cross-dimension lookup

**Status:** fixed; regression tests pass.
**Evidence:** `mixin/fixes/entity_reference/EntityReferenceMixin.java:47-59` (before the fix). When
the entity was not in the caller's level, the method read the owner from the per-tick
`interdimensionalEntityInfo` snapshot, called `waitForExclusiveWorldAccess(false)`, and then
returned `levelWithUUID.getEntity(uUID)` from the **pre-wait** level. The source carried the
explicit `// TODO what if the entity changed dimensions in the meantime`.

**Failure mode:** check-then-act. The entity can teleport to a third dimension while the lookup
waits for exclusive access, so the lookup is performed against a level that no longer owns it and
the caller can receive an entity that has just moved.

**Root cause:** the owner level and the lookup result were not revalidated after the blocking
exclusive-access acquisition.

**Fix:** extracted `common/mixin_support/CrossDimensionLookup.java`:

- same-level lookup first; no exclusive access is taken on a hit;
- the owner snapshot is consulted before paying for exclusive access (a UUID that no other level
  knows returns `null` without blocking);
- after `waitForExclusiveWorldAccess(false)` the owner is **re-resolved** and the entity is looked
  up again in that fresh owner;
- the result is returned only if it is non-null, not removed, and `entity.level() == ownerLevel`.

`fixes/entity_reference/EntityReferenceMixin` now delegates to it.

**Reproduction / test:** `src/test/java/no2/worldthreader/entity_reference/CrossDimensionLookupTest.java`.
It simulates the teleport-during-wait scenario (owner is the overworld before the wait and the
nether afterwards) and asserts that the entity from the *new* owner is returned, that a
disappearing owner or a removed entity yields `null`, that an entity outside the revalidated owner
level is rejected, and that same-level/no-owner hits do not acquire exclusive access.

**Trigger frequency:** the extra work only happens on a cross-dimension miss that the caller treats
as "some other dimension claims this UUID": one extra `getUUIDLevel` scan plus one entity lookup
after exclusive access. Same-level hits and unknown UUIDs take no exclusive access and no extra
work. The scan is the same one that was already performed once before the wait.

**Rollback:** revert to the single pre-wait owner lookup; the test
`ownerIsReResolvedAfterAcquiringExclusiveAccess` fails (returns the stale overworld entity).

---

## Follow-up — per-server debug flag

**Status:** done; regression test passes.

`WorldThreadingManager.DEBUG` was a `public static boolean`, so a restarted integrated server or
two server instances shared debug state. It is now a per-server `volatile boolean debug`
(`WorldThreadingManager`), synchronized from the unchanged `worldthreader:debug` game rule
(default still `false`) by `ModGameRules.syncDebugFlag`, and read through
`WorldThreadingManager.isDebugging(level)` / `isDebug()`. `ServerChunkCacheMixin` resolves the
flag from its own `ServerChunkCache.level`'s server, so there is no static read path left.

`src/test/java/no2/worldthreader/thread/WorldThreadingManagerDebugTest.java` asserts that two
managers have independent flags and that no static `debug`/`DEBUG` field exists.

