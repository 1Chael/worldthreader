# Essential Commands `/spawn` fails after dimension change with Worldthreader

**Title:** `/spawn` (and `/warp`, `/home`) silently no-op after dimension change with Worldthreader 3.1.0

**Versions:** Minecraft 26.2; Fabric; Essential Commands **0.41.0-mc26.2**; Worldthreader **3.1.0** (`port/26.2`). `worldthreader:active` start-time only; no Worldthreader code changed.

**Steps:** Player runs `/spawn` `/warp` `/home` before changing dimension → works. Change dimension; run `/spawn` `/warp` `/home` → fails. Vanilla `/tp` still works (user-tested). Rejoin; retry `/spawn` `/warp` `/home` → works.

**Expected:** teleport. **Actual:** no teleport. **Workaround:** rejoin.

**Verified:** vanilla `/tp` works after dimension change; no WT patch; no EC patch. **Inferred, not proven:** stale `ServerPlayer` in `PlayerData` or queued task. **CONFIRMED source:** `PlayerData.player` `PlayerData.java:62,435-439`; `PlayerTeleporter.teleport` `PlayerTeleporter.java:69-82`; `execTeleport` `:92-110`. 

**Suspected lines:**
- EC `PlayerData.java:62,435` `private ServerPlayer player` + `updatePlayerEntity`; `PlayerDataManager.java:232-245` `handlePlayerDataRespawnSync`; `PlayerTeleporter.java:49-61,69-70,92-110`. 
- EC `PlayerDataManager.java:189-209` `scheduleTask`; `:169-181` tasks; `TeleportManager.java:50-103`. 
- EC `ServerPlayerMixin.java:65-79` `onTeleportBetweenWorlds`, `onWorldChanged`; `PlayerListMixin.java:51-107`. 
- **Not using** `ServerPlayerEvents.AFTER_RESPAWN` / `ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL` (current Fabric names; `ServerEntityWorldChangeEvents.AFTER_PLAYER_CHANGE_WORLD` not present in checked API). 
- WT `WorldThreadingManager` `worldThreadSet` + `ExclusiveAccess.Ownership`; `instance_swap.ServerPlayerMixin` `swapPlayerWithNewInstance`; `instance_swap.PlayerListMixin.worldthreader$swapRemovedPlayerWithNewCopy` `PlayerList.respawn`; `departure.ServerPlayerMixin.convertSelf...` `cir.setReturnValue(null)`. 

**Question for EC:** refresh `PlayerData.player` and queued teleports on dimension-change/new `ServerPlayer`; skip stale/removed `this`; use `PlayerList` live player by UUID; hook `AFTER_RESPAWN`/`AFTER_PLAYER_CHANGE_LEVEL`. **No claim of exact failure.**

**Patched fork (local, not posted):** `/mnt/p5/pwr-external/Essential-Commands`, branch `fix/stale-player-after-dimension-change`. Patched jar `/mnt/p5/pwr-external/Essential-Commands/build/libs/essential_commands-0.41.0-mc26.2+wt1.jar`. Patch `/mnt/p5/pwr-external/Essential-Commands/build/libs/essential-commands-wt1.patch`. PR `/mnt/p5/pwr-external/Essential-Commands/build/libs/PR.md`.
