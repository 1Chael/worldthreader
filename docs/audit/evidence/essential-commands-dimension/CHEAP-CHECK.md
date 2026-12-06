# Cheap `javap` ordering check

**Stop: no confirmed Worldthreader defect; no fix.** No code changed.

- EC `PlayerListMixin.onRespawnPlayer` `PlayerList.respawn`, `@At INVOKE
  ServerPlayer.restoreFrom`, `handlePlayerDataRespawnSync` (`PlayerListMixin.java:51-64`).
- Vanilla `PlayerList.respawn` `new ServerPlayer`, `restoreFrom`, returns; CONFIRMED.
- WT `PlayerListMixin.worldthreader$swapRemovedPlayerWithNewCopy` calls
  `PlayerList.respawn`, `restoreFrom`, returns, restores fields (`...:43-...`).
- CONFIRMED WT calls hook; **not reordering/skipping `restoreFrom`.** EC `PlayerData`
  update INFERRED not proven. 
- EC `ServerPlayerMixin.onTeleportBetweenWorlds` `PlayerList.sendAllPlayerInfo`
  `@At INVOKE` `PlayerData.updatePlayerEntity`. WT `convertSelf...` cancels
  `ServerPlayer.teleport` before; WT target `ServerPlayer.teleport` later; `PlayerList.sendAllPlayerInfo`. UNVERIFIED order effect.
- Vanilla Fabric `ServerPlayerEvents.AFTER_RESPAWN` fires in Fabric `PlayerListMixin`;
  `ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL`. **CONFIRMED Fabric events exist; not re-checked live order.** WT calls `PlayerList.respawn`; not proven `sendAllPlayerInfo` skipped. Not firing extra. No claim EC fixed.
- **Keep upstream issue; no `PlayerData` patch; no event patch; no WT patch.**
