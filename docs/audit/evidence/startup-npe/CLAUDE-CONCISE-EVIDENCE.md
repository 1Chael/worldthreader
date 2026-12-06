# Concise evidence for Claude (no full-log dump)

**No modification after this. Report only.** `active` start-time only; Fix A/B untouched; no new locks; no hot-path exclusive; no push; `plan.md` untouched.

## Inputs

- `evidence.log` **617 lines**, not huge: `/mnt/p5/Server/minecraft/rop_privilege/logs/evidence.log`.
- `latest.log` **888,114 lines**, messy: `/mnt/p5/Server/minecraft/rop_privilege/logs/latest.log`. Do not read whole; `grep`. 
- User says `evidence.log`: **did nothing after server started, then crashed**. 
- User says `/spawn`, `/warp`, `/home` fail after dimension change; **rejoin then try again works**. **USER REPORTED, not reproduced.** 
- Earlier `latest.log` had no failed `/spawn` excerpt. 

## `evidence.log` filtered facts

- MC26.2 + Worldthreader **3.1.0** + huge modpack + C2ME/Ledger/Lithium + Spark + Plan + Geyser + Arcade etc.
- Unrelated noise: `Plan` cannot bind `:8804`; `UnknownHostException MCSM...`; `offline-mode`; Geyser XBOX auth disabled; Spark `Timed out waiting for world statistics`; Via version; etc. **Not root.**
- Worldthreader `active=true`, `debug=true`; `Can't keep up ... 9107ms or 182 ticks behind`.
- Then **all 3 world threads** `worldthreader_minecraft:overworld/the_nether/the_end` throw `NullPointerException`.
- Watchdog: `A single server tick took 60.00 seconds`, `forcibly shutdown`, crash saved. 

## Root crash (CONFIRMED source + log)

Exception:
`java.lang.NullPointerException: Cannot invoke "no2.worldthreader.common.thread.ExclusiveAccess.exclusiveHolder()" because "this.exclusiveAccess" is null`

Stack:
`WorldThreadingManager.tryGiveAwayExclusiveWorldAccess(WorldThreadingManager.java:420)`
→ `WorldThreadingManager.barrier(...:332)`
→ `WorldThreadingManager.tickBarrier(...:292)`
→ `ServerWorldTicking.runWorldThread(...:36)`
→ `WorldThreadingManager` thread
→ `Thread.run`. 

**Source construction-order issue** `WorldThreadingManager`:
- `private final ExclusiveAccess exclusiveAccess;`
- constructor `worldThreadSet.startAll();` **then** `this.exclusiveAccess = new ExclusiveAccess(...)`. 
- world thread calls `tickBarrier()` immediately on start before `exclusiveAccess` assigned. 
**CONFIRMED.** Not same as `/spawn` stale-player issue. Not Fix A/B. Not a new lock. 

## `/spawn` `/warp` `/home` evidence

- No exception stack for failed `/spawn` in `latest.log` searched or `evidence.log`. 
- `failedTeleports`, `recoverFailedTeleports`, `PLAYER_SWAP_4_LEVEL`, `TeleportInbox`, `Fix A`, `EssentialCommands`, `spawn/warp/home` not shown in concise `evidence.log`. 
- Rejoin workaround **user reported**. `PlayerData` `ServerPlayer` recreated on connect; `PlayerDataManager` updates; no proof. 
- Essential `PlayerData.player` + `PlayerList.respawn` + Worldthreader `ServerPlayer` swap hypothesis **INFERRED**, not proven. 
- No code patch. Need red test + repro matrix + logs `fired` line + `active=false` baseline. 

## Give Claude

Use `evidence.log` 617 lines + `latest.log` grep. **No need for full 888k output.** 
