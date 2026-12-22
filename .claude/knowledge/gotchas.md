# Gotchas

Paths are relative to `src/main/java/me/remag501/bunker/`. Line numbers are for `main` unless a PR is
named.

## TaskService (core-api)
- **`subscribe` passes the elapsed tick count, not the run number.** With interval 5, the logic sees
  0, 5, 10, ... Compare timeouts against ticks. On main: `service/BunkerWorldLifecycleService.java:70`
  (`attempt >= 40` = 2 s, meant 10 s), `managers/BunkerCreationManager.java:374` (3 s, meant 30 s) and
  `addBunkers` (`:326-338`, created one world for any N ≤ 60). Fixed by #15.
- **`subscribe(owner, name, ...)` with `allowDuplicates=false` replaces an existing task with the same
  owner and name.** `service/NpcService.java:34` named every level's spawn `npc-spawn-<world>`, so
  bootstrapping `main` + an upgrade in one tick cancelled `main`'s NPCs. Use a unique name per job
  (#13 adds the level).
- Use `TaskService.delay(1, ...)` to get back to the main thread after `getChunkAtAsync` or another
  future; don't use the Bukkit scheduler.

## Worlds
- `bunker_template` (the default `templateWorldName`, `config.yml:27`) also starts with `bunker_`.
  Filters on `startsWith("bunker_")` match it: `listeners/BunkerWorldBootstrapListener.java:24`
  (teardown) and `listeners/OpenContainer.java:28` (vault/menu rules). `shouldManageWorld`
  (`BunkerWorldLifecycleService.java:129-136`) excludes it explicitly. To match real bunkers only,
  use `bunker_<digits>` or `bunker_preview` (`runtime/OwnedCloneReconciler.isBunkerWorld`, #13).
- bunkers.yml stores `bunker_<n>.slime` but Bukkit world names have no suffix. Always go through
  `normalizeStoredWorldName` (`BunkerCreationManager.java:293-300`).
- bunkers.yml top-level keys mix the counters (`totalBunkers`, `assignedBunkers`) with player UUIDs.
  Every scan of `getKeys(false)` must skip the counters (`BunkerCreationManager.java:144,169`).
- Bunker worlds aren't loaded after a restart. `Bukkit.getWorld("bunker_<n>")` is usually null. Load
  through `executeWhenWorldLoaded/Ready`. (#14 fixed `assignBunker` and `playerupgrade` doing this.)
- Only `executeWhenWorldReady` bootstraps. The `WorldLoadEvent` bootstrap is commented out
  (`BunkerWorldBootstrapListener.java:13-20`), so a world loaded by anything else has no NPCs or
  holograms.
- On main, the bootstrapped flag is cleared only by the plugin's own idle unload
  (`BunkerWorldLifecycleService.java:122-124`). Any other unload (preview reset) means the next load
  isn't bootstrapped. #13 clears it on every `WorldUnloadEvent`.
- The preview world has no loader (`BunkerCreationManager.java:393-396`). It's never saved and is
  deleted and recreated by `/ba preview`.
- `getDataFolder()` in `BunkerCreationManager.java:426` looks the plugin up by name (`"BGSBunker"`).
  Renaming the plugin in plugin.yml breaks world creation.

## NPCs and holograms
- Template `Location`s in `BunkerInstance` are shared by every bunker. `setWorld` on them in place
  moved NPCs/holograms between bunkers (`NpcService.java:42`, `HologramService.java:30`). Always
  `clone()` first (#13).
- Citizens `NPC.clone()` creates the copy in the **persistent** registry. Citizens autosaves it, so
  without `SHOULD_SAVE=false` a clone survives a crash and is respawned when its world loads (#13).
  `clone()` copies the template's persistent metadata; set your own markers after cloning.
- Citizens loads saved NPCs a tick after it enables. A reconcile in `onEnable` must run again on
  `CitizensEnableEvent` (#13).
- Hologram clones are created with `temp=true` (`HologramService.java:45`), so DecentHolograms never
  saves them. They do survive a plugin-only reload.
- On main, hologram teardown deletes by the names in the **current** config and needs the owner
  (`BunkerCreationManager.java:236-277`). A renamed hologram or an unknown owner left clones. #13 tracks
  clone names per world instead.
- `remove-holograms` only ran when an upgrade was granted, so removed holograms came back on the next
  load. #13 re-applies them at bootstrap.

## Commands
- `/bgs <sub>` (BGSCore `CommandManager`) calls this plugin's `onCommand`/`onTabComplete` directly and
  skips plugin.yml permissions. Check permissions inside the executor (`BunkerAdminCommand.java:47`;
  tab completion after #17).
- `/bunkeradmin add` only works for players (`BunkerCreationManager.java:301`), not the console.
- New commands go in plugin.yml **and** `commandService.registerSubcommand(...)` (AGENTS.md).

## Listeners and tests
- The listener subscriptions don't set `.owner(...)/.namespace(...)` (commented out in
  `listeners/BunkerWorldLifecycleListener.java:16-27`), so `unregisterListener` in `onDisable`
  (`BunkerPlugin.java:79`) removes nothing.
- Tests can't load ASP, Citizens, DecentHolograms, WorldEdit, NextGens or core-api classes. They're
  `compileOnly` and not on the test classpath, and `BunkerCreationManager` calls
  `AdvancedSlimePaperAPI.instance()` in its constructor (`:49`). Put testable rules in plain classes
  (`core/BunkerInventory`, `runtime/*`) and test commands with MockBukkit using null dependencies
  (`BunkerAdminCommandPermissionTest`, #17).
