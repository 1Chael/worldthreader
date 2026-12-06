# Worldthreader finding (evidence; proposed, not implemented)

**ID WT-EC-STALE-PLAYER. Tier: CONFIRMED WT uses `PlayerList.respawn` + new
`ServerPlayer`; CONFIRMED EC `PlayerData` stores `ServerPlayer`; effect INFERRED.**

- Vanilla `ServerPlayer.teleport` `26.2`: same `this`, `unsetRemoved`,
  `setServerLevel`, `addDuringTeleport(this)`, `triggerDimensionChangeTriggers`.
- Worldthreader `instance_swap.ServerPlayerMixin` adds `swapPlayerWithNewInstance`;
  `PlayerListMixin.worldthreader$swapRemovedPlayerWithNewCopy` calls
  `PlayerList.respawn`, new `ServerPlayer`, `restoreFrom`, `useNewPlayer...`;
  `departure.ServerPlayerMixin.convertSelf...` cancels `ServerPlayer.teleport`.
- EC `PlayerData.player` `ServerPlayer`, `getPlayer`, `updatePlayerEntity`;
  EC uses mixins `handlePlayerDataRespawnSync` + `onTeleportBetweenWorlds`, not
  `ServerPlayerEvents.AFTER_RESPAWN` / `ServerEntityLevelChangeEvents.
  AFTER_PLAYER_CHANGE_LEVEL`. 
- CONFIRMED EC does not reference `AFTER_RESPAWN`/`AFTER_PLAYER_CHANGE_WORLD`/
  `AFTER_PLAYER_CHANGE_LEVEL`; UNVERIFIED WT order/fire. 
- Rejoin resets EC `PlayerData`; workaround not proof.

**Proposal (STOP AND ASK; no implementation):** on WT swap/dimension change, fire
same Fabric events vanilla fires (`AFTER_RESPAWN`, `AFTER_PLAYER_CHANGE_LEVEL`,
etc.) with correct old/new `ServerPlayer` + old/new `ServerLevel`, after `Player
List.respawn` fields `connection`,`serverLevel`,`unsetRemoved` set, on owning
world thread. Or guarantee EC's injection points `PlayerList.respawn` `@At
restoreFrom`/`addDuringTeleport` + `ServerPlayer.teleport` `@At sendAllPlayerInfo`
run. No `PlayerData` patch. No EC patch. No new lock/exclusive.
