# Essential Commands + Worldthreader: `/spawn`, `/warp`, `/home` after dimension change

No code changed yet. **No fix without reproduction + red test.** Evidence tier
per claim. No Fix A/B. No `active` change. No new locks. No hot-path exclusive.

## Symptom (USER REPORTED, not reproduced here)

MC26.2 + Worldthreader 3.1.0 + Essential Commands. Player who has **not** changed
dimension: `/spawn`, `/warp`, `/home` work, including to other dimensions. After
player enters a different dimension, `/spawn`, `/warp`, `/home` stop working.
Without Worldthreader works. **Vanilla `/tp` behavior UNVERIFIED.** 

## Evidence requested + available

- No `latest.log` with failed `/spawn` in `docs/audit/evidence/`. 
- Found `/mnt/p5/Server/minecraft/rop_privilege/logs/latest.log`. Searched
  `spawn`, `warp`, `home`, `failedTeleports`, `recoverFailedTeleports`,
  `TeleportInbox`, `PLAYER_SWAP_4_LEVEL`, `Fix A`, `Essential`, errors. **No
  failed-spawn excerpt found in that log.** Ask user for the log from the failing
  server if a precise stack is needed. 
- **Essential Commands jar 0.41.0-mc26.2** copied read-only
  `essential_commands-0.41.0-mc26.2.jar`; `javap -p -c`. 

## Essential Commands teleport path (CONFIRMED from javap)

`SpawnCommand.exec`: `WorldDataManager.getSpawn`, `PlayerData.accessFromContext
OrThrow`, `PlayerTeleporter.requestTeleport(ServerPlayer, MinecraftLocation,
MutableComponent)`. 

`WarpTpCommand.exec`: `WorldDataManager.getWarp`, `WarpLocation.hasPermission`,
`PlayerTeleporter.requestTeleport`. 

`HomeCommand.exec`: `PlayerData.getHomeLocation`, `PlayerData.getPlayer`,
`PlayerTeleporter.requestTeleport`. 

`PlayerTeleporter.requestTeleport` (CONFIRMED): `PlayerData`, `MinecraftLocation`,
`MutableComponent`; `new QueuedLocationTeleport`; `requestTeleport(QueuedTeleport)`.
If bypass delay / `TELEPORT_DELAY_TICKS <=0`: immediate `teleport(...)`. Else
`TeleportManager.queueTeleport(...)`. 

`TeleportManager` (CONFIRMED): `queuedTeleportMap` `ConcurrentHashMap`, key
`ServerPlayer.getUUID`, value `QueuedTeleport`, `ServerPlayerEntityAccess.ec$set
QueuedTeleport`, `ec$endQueuedTeleport`. `PlayerDataManager.TICK_EVENT` `onTick`.
`PlayerDataManager.scheduleTask` uses `ConcurrentLinkedQueue` and drains on tick.
`activeTeleportRequests`. 

`PlayerTeleporter.teleport` (CONFIRMED): `PlayerData.getPlayer`; checks
`ALLOW_TELEPORT_BETWEEN_DIMENSIONS` / perm bypass; compares `MinecraftLocation.
dim()` `ResourceKey` to `ServerPlayer.level().dimension()` `ResourceKey`; 
**not `==` entity**, **not stale `PlayerData.player`**, but uses `player.level()`
current. `execTeleport`. 

`execTeleport` (CONFIRMED): `ServerPlayer.level().getServer()`;
`MinecraftServer.getLevel(MinecraftLocation.dim())`; NPE `Could not find teleport
target world` if null; `ServerPlayer.blockPosition`; `Vec3` dest;
`ServerPlayer.teleportTo(ServerLevel, double,double,double, Set.of(), float,float,
boolean false)`; `sendTeleportMessage`; `TELEPORT_FOLLOWERS`. 

**Which thread?** Commands are registered vanilla; CONFIRMED `GameRuleCommand`
uses `CommandSourceStack`. NOT confirmed from EC bytecode that EC runs async.
Worldthreader `multiThreadWorldLoop` runs on world threads + main; `multiThread
edPhase`; `DefaultDispatcher-worker-1` Fix A warning in real log. EC `schedule
Task` uses `PlayerDataManager` `ConcurrentLinkedQueue`, not necessarily world
thread. **INFERRED:** `/spawn` command currently executed on Server thread; not
blocked. Need live `jcmd` reproduction. 

**Delay mechanism:** CONFIRMED `TELEPORT_DELAY_TICKS`, queue; `TeleportManager.
tick`; `queuedTeleport` keyed UUID; `ec$setQueuedTeleport`; `ec$endQueued
Teleport`. `PlayerData` `scheduleTask`. `requestTeleport` also `QueuedTeleport`
`complete`. 

## Worldthreader teleport path (CONFIRMED source)

`MinecraftServerMixin.multiThreadWorldLoop`; `activeAtStart`. 
`ServerPlayerMixin` (`dimension_change.departure`): `teleport(TeleportTransition)`
HEAD `dummy check`; at `ServerLevel.removePlayerImmediately` shift AFTER cancel:
if `DimensionChangeHelper.shouldConvertSelfToTeleportedEntityInfo(newLevel)` =
`WorldThreadingManager.isWrongThreadForWorld(destination)`, convert self to
`TeleportedEntityInfo`, `worldthreader$onEntityDepartsFromServerWorld`, target
`worldthreader$receiveTeleportedEntity(source, info)`, `cir.setReturnValue(null)`.
Cross-dim if called wrong thread `instance_swap.ServerPlayerMixin` throws
`Must create new player on destination world thread!`. 

`instance_swap.PlayerListMixin.worldthreader$swapRemovedPlayerWithNewCopy`:
`PLAYER_SWAP_4_LEVEL` ThreadLocal; `respawn(previous,true,null)`, `newLevel`,
`removePlayerImmediately`, `TeleportTransition.newLevel` swapped, `respawn...`;
`finally PLAYER_SWAP_4_LEVEL.remove()`. 
`PlayerList` `respawn` `ServerPlayer` instance swap. `ServerPlayerInstanceSwapper`.
`ServerPlayerMixin` `@ModifyReceiver`s `useNewPlayer...`. 
Essential `PlayerListMixin.onRespawnPlayer` `handlePlayerDataRespawnSync`
update `PlayerData` + profile + `ec$setPlayerData`. 
Essential `ServerPlayerMixin.onTeleportBetweenWorlds` `PlayerData.updatePlayerEntity`
at `PlayerList.sendAllPlayerInfo`; **CONFIRMED this injection point is before
Worldthreader `convertSelf` cancellable path**. Not enough evidence `PlayerData`
update is skipped. 

`ServerLevelMixin.receivedEntities` `TeleportInbox`. `worldthreader$finishReceiving
TeleportedEntities` `nonPassengerArriveInWorld`. `failedTeleports` `Concurrent
Set`; `receiveFailedTeleport`; `recoverFailedTeleports` `restoreEntityInWorld`.
`ServerWorldTicking` `RECEIVE_TELEPORTS`, `TICK_AFTER_TELEPORT`, `RECOVER_FAILED_
TELEPORTS`, barriers, `recoverFailedTeleports`. `failedTeleports` never permanent
for player? **INFERRED** need runtime. 

`PlayerData` `getPlayer`, `updatePlayerEntity`, `getLevel`; Essential `PlayerData
.player` CONFIRMED field. `PlayerData` `level()` etc UNVERIFIED. `Minecraft
Location.dim` target saved; player `level()` current. 

## Call trace for player in nether after dimension change

User path `/spawn` etc on player now in nether. 

1. `ServerPlayer.level()` should be current `ServerLevel` (nether; Worldthreader
   `setServerLevel` / instance swap). **CONFIRMED calls; live state UNVERIFIED.**
2. `PlayerData.player` should be updated `handlePlayerDataRespawnSync` on swap;
   `onTeleportBetweenWorlds` may not fire. **INFERRED; live UNVERIFIED.**
3. `PlayerDataManager.scheduleTask` drains on `PlayerDataManagerTickCallback`;
   `TeleportManager.tick`. Which thread UNVERIFIED. 
4. `MinecraftServer.getLevel(target.dim)` target `ServerLevel`. 
5. `ServerPlayer.teleportTo(...)` -> `ServerPlayer.teleport(TeleportTransition)`
   in vanilla; Worldthreader hooks. 
6. If called on **not target world thread** while multi-threaded, Worldthreader
   converts `ServerPlayer` to `TeleportedEntityInfo` and queues to `TeleportInbox`.
   `cir.setReturnValue(null)`. 
7. `ServerWorldTicking` drains `receivedEntities`, swaps `ServerPlayer`, `recover
   FailedTeleports`. 
8. `PLAYER_SWAP_4_LEVEL` set/cleared in `try/finally`. **CONFIRMED.** Not enough
   evidence not cleared. 

## Candidate first failure points to test (not conclusions)

- `PlayerData.player` stale after dimension change because Essential's update on
  `sendAllPlayerInfo` is cancelled/skipped. **INFERRED.**
- `PlayerDataManager.scheduleTask`/`TeleportManager.tick` queued teleport keyed
  UUID not drained on correct thread after dimension change. **INFERRED.**
- `PlayerDataManager.scheduleTask` `scheduledTasks` queued while no tick/dimension
  change; UNVERIFIED. 
- `PLAYER_SWAP_4_LEVEL` not cleared/wrong thread. **INFERRED; CONFIRMED finally
  clear.** 
- `failedTeleports` not recovered for the failing interleaving. **INFERRED.** 
- `WorldThreadingManager.isWrongThreadForWorld` true on Server thread command
  path; Worldthreader queue drops. **INFERRED.** 
- `recoverFailedTeleports` not called because order. 
- `EntityReference` stale. Not directly shown. 
- `PLAYER_SWAP_4_LEVEL` `null`. 

## Reproduction plan (test-only allowed; not implemented as fix)

Matrix `never-changed`, `changed-once`, `changed-and-returned`; target same/
other dimension; immediate/delayed. `worldthreader:active=false` start baseline
pass. Real EC jar preferred; fake player mimic fallback. 

**CONTROL-A** 5/5, `ready=1`, `fired` line. Hard timeouts. No claim. 

## UNVERIFIED

Live reproduction not run; no failed `/spawn` log excerpt; no `jcmd`; vanilla
`/tp`, `/respawn`, `/spreadplayers`, `/execute in`, portals, bed/anchor respawn,
`/spawn`, `/warp`, `/home` not tested. 
