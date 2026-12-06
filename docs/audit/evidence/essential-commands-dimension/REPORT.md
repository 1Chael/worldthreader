# Findings + verification report

**No code changed. No red test yet; no root cause proven; no fix implemented.** Per
rules, no fix before evidence + reproduction + red test. 

## Findings (ID, tier)

- **EC-1 `/spawn`, `/warp`, `/home` all call `PlayerTeleporter.requestTeleport`.**
  Tier CONFIRMED from `javap`. 
- **EC-2 `PlayerTeleporter.teleportTo(ServerLevel,...)`.** Tier CONFIRMED.
  `ALLOW_TELEPORT_BETWEEN_DIMENSIONS`; `dim` `ResourceKey`; `getLevel`; `exec
  Teleport`. 
- **EC-3 Delayed queue.** Tier CONFIRMED. `TELEPORT_DELAY_TICKS`;
  `queuedTeleportMap` UUID; `ConcurrentHashMap`; `scheduleTask`;
  `PlayerDataManagerTickCallback`; `TeleportManager.tick`. 
- **EC-4 Command thread not proven.** Tier UNVERIFIED. CONFIRMED not hot-path
  exclusive. 
- **WT-1 Worldthreader dimension change can replace `ServerPlayer`.** Tier
  CONFIRMED source. `teleport(TeleportTransition)`; `swapPlayerWithNewInstance`;
  `PlayerList.respawn`; `TeleportInbox`; `PLAYER_SWAP_4_LEVEL`. 
- **WT-2 `PLAYER_SWAP_4_LEVEL` cleared.** Tier CONFIRMED `finally`. 
- **WT-3 `failedTeleports`.** Tier CONFIRMED source; permanent loss INFERRED. 
- **WT-4 Worldthreader converts `ServerPlayer` to `TeleportedEntityInfo` on wrong
  thread.** Tier CONFIRMED source; effect on EC INFERRED. 
- **WT-5 `onTeleportBetweenWorlds` injection point.** Tier CONFIRMED bytecode;
  skipped by Worldthreader cancellable path INFERRED. `onRespawnPlayer` updates
  PlayerData. 
- **WT-6 `PlayerData.player` stale.** Tier INFERRED. 
- **Symptom real.** Tier USER REPORTED, not reproduced. 

## Commits

- `docs: Essential Commands dimension-change evidence + analysis`. 
No defect fix commits. `active` start-time-only unaffected; no Fix A/B. 

## Repro matrix (before/after)

Not run. Planned never-changed/changed-once/changed-and-returned × same/other
dimension × immediate/delayed. `active=false` baseline. 

## Real counts

build not rerun for no code; no red/green test; no live probe; no `jcstress`
delta; no `smoke` delta in this task. 

## UNVERIFIED exact reason

- Live EC reproduction not run; no failed `/spawn` excerpt in `docs`; ask user
  for `latest.log`. 
- Real EC 26.2 jar saved; not run. 
- `jcmd`, `jfr`, Worldthreader logs for failed EC command not captured. 
- vanilla `/tp` and other commands not tested. 
- `PlayerData.player`, `queuedTeleport`, `scheduledTasks`, `PLAYER_SWAP_4_LEVEL`,
  `failedTeleports`, `PlayerList` nulls not measured live. 
