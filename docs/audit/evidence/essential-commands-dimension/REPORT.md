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

## Source read tag

`Essential-Commands` tag `0.41.0-mc26.2`, commit `2921bd4cf...`. `PlayerTele
porter`, `TeleportManager`, `QueuedTeleport`, `PlayerData`, `PlayerDataManager`,
`ServerPlayerMixin`, `PlayerListMixin`, configs. `ANALYSIS.md`. 

## Same-class check

| Path | Source/tier | After-dimension status |
|---|---|---|
| `/tp` | vanilla `TeleportCommand.teleportToPos` `Entity.teleportTo(ServerLevel,...)`; `teleportToEntity`; not EC | **UNVERIFIED live**; not shown to break in user report. Vanilla same `ServerPlayer`; Worldthreader hooks `ServerPlayer.teleport`. |
| `/spreadplayers` | `SpreadPlayersCommand`, target `ServerLevel`, teleport; not EC | **UNVERIFIED live.** Same `ServerPlayer.teleport` class. |
| `/respawn` / bed / anchor respawn | `PlayerList.respawn` creates **new `ServerPlayer`**; `restoreFrom`; `ServerPlayer.findRespawnPosition...`; `missingRespawnBlock` | **UNVERIFIED live**; `PlayerList` hooks; `PlayerDataManager` update. `RESPAWN` separate from dimension `ServerPlayer.teleport`. `/respawn` stale `PlayerData` not proven. |
| portals | `ServerPlayer.teleport(TeleportTransition)`, portal `TeleportTransition`, `PlayerList` | Worldthreader built-in `dimension_change` tests `nether_portal`. **Live portal matrix UNVERIFIED**; user portals. |
| `/execute in` | vanilla `execute in ... run tp`; `CommandSourceStack`; `/tp` path | Worldthreader comments `execute in ... tp`; `instance_swap`. **UNVERIFIED live.** |
| Ledger | `com.github.quiltservertools.ledger` stores `ServerPlayer` references; `DatabaseManager` `MinecraftServer.overworld`; `ActionQueueService`; **Fix A non-participant warning** in real log | **UNVERIFIED effect on `/spawn`; real Fix A triggered.** Not patch Fix A. `ledger-1.3.23.jar`. |
| Arcade events | stack `arcade-events-server`, `ServerGamePacketListenerImpl` wraps `onDisconnect`, `PlayerRespawnCallback`, `broadcastDisconnectEvents` | **UNVERIFIED effect; not in `mods` dir found; real previous stack.** No patch. |

## No fix

No Worldthreader `PlayerList.respawn` preserve-identity change. No vanilla-
visible dimension-change change. No patch EC. No `!=`→`equals`. No `PlayerData`
resolve-by-UUID. No `PLAYER_SWAP_4_LEVEL` changes. 
