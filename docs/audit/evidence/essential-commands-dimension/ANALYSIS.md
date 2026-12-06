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

---

# Source read (tag `0.41.0-mc26.2`, commit `2921bd4cf0225c125e71c94152a77ed4d6319757`)

Source cloned `/mnt/p5/pwr-external/Essential-Commands`. No code patch.

## `PlayerTeleporter.requestTeleport` (CONFIRMED)

`PlayerTeleporter.java`:
- L44-58 `requestTeleport(PlayerData,...)`; L49 `ServerPlayer player =
  queuedTeleport.getPlayerData().getPlayer()`; `playerHasTpRulesBypass`;
  `CONFIG.TELEPORT_DELAY_TICKS <= 0` immediate `teleport(...)`, else
  `TeleportManager.queueTeleport`. 
- L60-62 `requestTeleport(ServerPlayer,...)` gets `PlayerData.access(player)`.
- `PlayerData.access` L589-591 `((ServerPlayerEntityAccess) player).ec$getPlayerData`.
- `PlayerData.accessFromContextOrThrow` L593-597 `context.getSource().getPlayerOrException`.
- `/spawn`/`/warp`/`/home` `PlayerTeleporter.requestTeleport`. 
- `teleport` L69-83 `PlayerData.getPlayer`; `ALLOW_TELEPORT_BETWEEN_DIMENSIONS`;
  `dest.dim() != player.level().dimension()`; `execTeleport`. 
- `execTeleport` L92-111 `playerEntity.level().getServer`; `getLevel(dest.dim())`;
  NPE; `teleportTo(ServerLevel,...)`; `sendTeleportMessage(playerEntity,...)`; 
  `TELEPORT_FOLLOWERS`. 
- `sendTeleportMessage` L207-219 `playerAccess.ec$getPlayerData().sendMessage`. 

**NOTE (CONFIRMED code, INFERRED effect):** `dest.dim() != player.level().dimension()`
uses reference `!=`, not `equals`. `ResourceKey` canonicalization not proven. But
`ALLOW_TELEPORT_BETWEEN_DIMENSIONS` default **true**
(`EssentialCommandsConfig.java` L82), so this check is normally skipped. 

**NOTE:** `playerEntity.teleportTo(...)` return value ignored; `sendTeleportMessage`
receives original `playerEntity`, not a possible swapped `ServerPlayer` return.
But `PlayerData` update `onRespawnPlayer`/`onTeleportBetweenWorlds`. No proof
message/swapped instance is why `/spawn` stops. 

## `TeleportManager.tick` (CONFIRMED)

`TeleportManager.java`:
- `queuedTeleportMap = ConcurrentHashMap<UUID,QueuedTeleport>`.
- `init` `PlayerDataManager.TICK_EVENT.register(... instance.tick(server))`.
- `PlayerDataManager.init` `ServerTickEvents.END_SERVER_TICK` `tick(server)`.
- `PlayerDataManager.tick` `END_SERVER_TICK` `server.overworld().updateSleepingPlayerList`;
  `TICK_EVENT`; `onTickEnd`. 
- `scheduleTask` `nextTickTasks.add`; `synchronized(nextTickTasks)`; `snapshot`, clear,
  run; then `TICK_EVENT`. `scheduleTask` id avoids duplicates. 
- `tick` `queuedTeleport.tick`, `TELEPORT_INTERRUPT_ON_MOVE` (default **false**;
  `EssentialCommandsConfig.java` L80), `hasMovedThisTick`, `initialPosition`
  distance `maxMove`, `remove`, `PlayerTeleporter.teleport`; `ticksRemaining<0`.
- `onPlayerDamaged` `TELEPORT_INTERRUPT_ON_DAMAGED`, `ec$endQueuedTeleport`,
  `queuedTeleportMap.remove`, `ec$getQueuedTeleport`. 
- `queueTeleport` `ConcurrentHashMap.put(UUID,...)`, `ec$setQueuedTeleport`,
  `sendMessage`. 
- `QueuedTeleport` `PlayerData` not `ServerPlayer`; `initialPosition`;
  `complete()` `playerData.getPlayer` `ec$endQueuedTeleport`. 
- `TELEPORT_DELAY` default **0.0**, `TELEPORT_DELAY_TICKS=0`. Default `/spawn`
  immediate. 

## `PlayerData` (CONFIRMED)

`PlayerData.java` `private ServerPlayer player`; `getPlayer`; `updatePlayerEntity`
sets `this.player`, `setFlight`. `hasMovedThisTick`, `lastTickPos`, `onTickEnd`.
`PlayerDataManager.handlePlayerDataRespawnSync` update old+new + profile. 
`ServerPlayerMixin.ec$playerData`; `ec$getPlayerData`; `ec$setPlayerData`. 
`PlayerDataManager.scheduleTask` `nextTickTasks`. 

## Essential mixin injection (CONFIRMED)

`ServerPlayerMixin`:
- `onTeleportBetweenWorlds` `teleport(TeleportTransition)` `@At INVOKE
  PlayerList.sendAllPlayerInfo`, `PlayerData.updatePlayerEntity(this)`. 
- `onWorldChanged` `triggerDimensionChangeTriggers` RETURN; `scheduleTask` abilities.
- `onRespawn...` `PlayerListMixin`. 
`PlayerListMixin`:
- `onRespawnPlayer` `PlayerList.respawn` `@At INVOKE ServerPlayer.restoreFrom`;
  `handlePlayerDataRespawnSync(old,new)`.
- `onRespawnPlayer_forRespawnLocationOverwrite`, `onRespawnPlayer_afterSetPosition`. 
**`onTeleportBetweenWorlds` injection point `sendAllPlayerInfo` is before/inside
vanilla; Worldthreader `convertSelfToTeleportedEntityInfo` cancellable can bypass
it; `onRespawnPlayer` still on `PlayerList.respawn`.** Not proof PlayerData stale.

## Vanilla vs Worldthreader instance semantics (CONFIRMED)

Vanilla `ServerPlayer.teleport(TeleportTransition)` `26.2` bytecode: `aload_0`;
`unsetRemoved`; `setServerLevel(newLevel)`; `addDuringTeleport(this)`;
`triggerDimensionChangeTriggers`; `sendAllPlayerInfo(this)`. **Same `ServerPlayer`
object.** No `new ServerPlayer` in `ServerPlayer.teleport`. `PlayerList.respawn`
is separate respawn path, creates `new ServerPlayer` + `restoreFrom`. 

Worldthreader `dimension_change.instance_swap` adds `ServerPlayer` swap:
`instance_swap.ServerPlayerMixin.swapPlayerWithNewInstance` uses
`ServerPlayerInstanceSwapper.worldthreader$swapRemovedPlayerWithNewCopy`;
`PlayerListMixin.worldthreader$swapRemovedPlayerWithNewCopy` `PlayerList.respawn`
`newLevel`; `new ServerPlayer`; `useNewPlayer...`; `finally PLAYER_SWAP_4_LEVEL
.remove`. **Not vanilla same-object `ServerPlayer.teleport`.** 
`dimension_change.departure.ServerPlayerMixin.convertSelf...` cancels before
vanilla rest, queues `TeleportedEntityInfo`; `instance_swap` later on destination
`nonPassengerArriveInWorld`. 

`PLAYER_SWAP_4_LEVEL` `ThreadLocal`, `try/finally`. `ThreadLocals`. 

## Ranked hypotheses (source only; not reproduced)

**H1 stale `ServerPlayer`** — **mechanism CONFIRMED**, effect INFERRED. Vanilla
same object; Worldthreader new `ServerPlayer`. `PlayerData` update on respawn +
onTeleport + commands `PlayerDataManager`. `QueuedTeleport` holds `PlayerData`
not `ServerPlayer`; UUID keyed. But EC `ecQueuedTeleport` on old `ServerPlayer`
not explicitly copied by Worldthreader; `complete()` uses `PlayerData.getPlayer`
and `queuedTeleportMap` removes. Not proven `/spawn` no-op. **Top hypothesis.**

**H2 main-thread tick mutates player owned by world thread** — **CONFIRMED event
timing; Worldthreader effect INFERRED.** `TeleportManager.tick` `END_SERVER_TICK`
main; `scheduleTask`. Worldthreader `multiThreadWorldLoop` `isMultiThreadedPhase`
set true during `tickChildren`, `finally false`; `END_SERVER_TICK` after. 
`isWrongThreadForWorld` returns false when not multi-threaded. But Worldthreader
swap on destination thread; Fix A `DefaultDispatcher-worker-1` not EC. Need
`jcmd`. Not `convertSelf` on EC call proven. 

**H3 cancellation/validation** — **CONFIRMED source; cause INFERRED.** 
`onTeleportBetweenWorlds` `PlayerData.update`, not cancel; `onWorldChanged`
schedule; `PlayerList`; no `/spawn` `PlayerData` cancel. `teleport.interrupted.
moved/damage`; `TELEPORT_INTERRUPT_ON_MOVE=false`; `TELEPORT_INTERRUPT_ON_DAMAGED`
default UNVERIFIED; `hasMovedThisTick`; `initialPosition`. `convertSelf` could
bypass `onTeleportBetweenWorlds`. `onPlayerDamaged`. `AFK`. Not proven. 

**H4 `level()`/target `ServerLevel`** — **CONFIRMED calls; live UNVERIFIED.** 
`player.level()`, `MinecraftServer.getLevel(dest.dim)`; `!=` `ResourceKey`; 
Worldthreader `setServerLevel`, `isRecoveringTeleports` `getDimensionOrRecover`
null `ordinal=1`. `PlayerData` `player.level`. `getPlayerList`. No exception in
user report. Not proven. 

## No fix

No Worldthreader patch. No Essential Commands patch. No `PlayerData` resolve-by
UUID change. No `!=`→`equals`. No lock. No exclusive. No vanilla-visible change.
