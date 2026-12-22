# Architecture

Paths are relative to `src/main/java/me/remag501/bunker/`. "After #N" marks facts that depend on an
open PR.

## Wiring (`BunkerPlugin.onEnable`)
Constructor DI, no static singletons. Order:
1. `ConfigManager("bunkers.yml")` (runtime ownership) and `BunkerConfigManager` (config.yml templates).
2. core-api services: `BGSApi.events()`, `BGSApi.tasks()`, `BGSApi.commands()`.
3. Services: `HologramService`, `GeneratorService`, `NpcService`, `SchematicService`,
   `WorldGuardService`, `BunkerWorldLifecycleService`.
4. Managers: `BunkerCreationManager` (assignment, bootstrap/teardown, world creation, upgrades) and
   `AdminManager` (preview bunker).
5. Listeners (via `EventService`): `OpenContainer` (vault GUI, blocked menus in bunker worlds),
   `GeneratorBreakListener` (`bunker.breakgen`), `BunkerWorldLifecycleListener` (idle-unload checks),
   `BunkerWorldBootstrapListener` (teardown on `WorldUnloadEvent`).
6. Commands: `/bunker` (`BunkerCommand`) and `/bunkeradmin` (`BunkerAdminCommand`), each registered with
   Bukkit **and** as a `/bgs` subcommand through `CommandService`.

core-api used: `EventService` (all listeners), `TaskService` (all scheduling: `subscribe`, `delay`),
`CommandService` (`/bgs bunker`, `/bgs bunkeradmin`). No Bukkit scheduler or `@EventHandler` listeners.

## Data files
- `config.yml` (`BunkerConfigManager`): messages, `templateWorldName` (default `bunker_template`),
  `spawn`, and one section per **level** (`main`, `farm`, ...). A level has `schematics` (file in
  `plugins/BGSBunker/schematics/` + offset), `npcs` (template Citizens NPC `id` + coords), `generators`
  (NextGens type + coords), `holograms` (clone `name`, template `type` + coords) and `remove-holograms`
  (clone names of earlier levels to delete when this level is applied). Each level becomes a
  `core/BunkerInstance`. Locations are stored without a world.
- `bunkers.yml` (`ConfigManager`, read/written by `BunkerCreationManager`):
  ```yaml
  totalBunkers: 3            # bunker worlds that exist
  assignedBunkers: 2         # of those, owned by a player
  <player-uuid>:
    world: bunker_0.slime    # stored with the .slime suffix; code strips it
    upgrades: [farm]         # levels granted on top of main
  ```
  Saved synchronously on the main thread on every change.
- `slime_worlds/bunker_<n>.slime`: one file per bunker world (ASP `FileLoader`). The preview
  (`bunker_preview`) has no loader and is never saved.

## Bunker count and assignment
- On main: `totalBunkers`/`assignedBunkers` are counters. `/ba add N` raises the total, and
  `assignBunker` hands out `bunker_<assignedBunkers>`.
- After #15: the count is **derived** from the `bunker_<n>.slime` files (`core/BunkerInventory`).
  `refreshBunkerCount()` recomputes it on enable, on `/ba reload` and after each world `/ba add` saves,
  and corrects bunkers.yml if it disagrees. `assignBunker` gives the lowest existing world nobody owns.
  `/ba add` creates the lowest missing index and counts a world only after its file is saved.
- `/bunker` with no bunker calls `assignBunker`. After #14 it sends `outOfBunkers` when none is free and
  places the starter generators once the world has loaded.

## World lifecycle (`service/BunkerWorldLifecycleService`)
- Bunker worlds are not loaded at startup. `executeWhenWorldLoaded(name, ...)` reads the slime file,
  loads it with ASP, then polls with TaskService until `Bukkit.getWorld(name)` exists (10 s timeout
  after #15).
- `executeWhenWorldReady(name, bootstrap, onReady, onFailure)` also runs `bootstrap` once per load
  (`ensureBootstrapped`, keyed by lowercase world name). Callers: `/bunker`, `/ba tp`, preview, and
  `/ba playerupgrade` (after #14). The `WorldLoadEvent` bootstrap is commented out, so a world loaded
  any other way is **not** bootstrapped.
- Bootstrap = `BunkerCreationManager.bootstrapRuntimeSystems(world, owner)`: world settings,
  WorldGuard flags, and NPC + hologram clones for `main` + the owner's upgrades. Schematics and
  generators are **not** re-applied: they're saved in the world (generator rehydration is disabled).
- Unload: `PlayerChangedWorldEvent`/`PlayerQuitEvent`/`PlayerKickEvent` schedule `scheduleUnloadCheck`
  (5 s later, unload with save if empty). `WorldUnloadEvent` for `bunker_*` runs
  `teardownRuntimeSystems`. After #13 every unload also clears the bootstrapped flag.
- Creation (`createBunkerWorld`): clone the template slime world, load it, save it a tick later,
  wait for the world, then paste the `main` schematics and set WorldGuard flags. After #15 a new
  bunker (not the preview) is unloaded 2 s after its schematic is pasted.

## NPC and hologram ownership
- Clones only exist while their bunker world is loaded. NPCs are Citizens clones of the template NPC
  ids; holograms are DecentHolograms clones named `<world>_<name>`, created with `temp=true` (not saved
  to file).
- After #13:
  - `runtime/SessionCloneRegistry` tracks every clone per world and slot (level + template entry).
    Spawning reserves the slot first, so it is idempotent. A spawn that finishes after teardown
    deletes its clone.
  - NPC clones have `SHOULD_SAVE=false` (Citizens doesn't save them) and the persistent marker
    `bgsbunker-world=<world>` (`NpcService.OWNER_KEY`).
  - `runtime/OwnedCloneReconciler` finds untracked bunker clones: an NPC with the marker, or (older
    clones) an NPC in a `bunker_<n>`/`bunker_preview` world with a template NPC's name; a hologram named
    `bunker_<n>_*`/`bunker_preview_*`. Templates are never touched.
  - Reconcile runs: on enable and on `CitizensEnableEvent` (all worlds); at the start of each
    bootstrap (that world); at teardown after removing the tracked clones (that world); on disable
    (everything).
- On main the clones are tracked only in `NpcService.spawnedNpcs` (NPCs) or by config names
  (holograms); see gotchas.

## Upgrades
- `/bunkeradmin playerupgrade <player> <level>` grants a level to an online player's bunker: it
  records it under `upgrades` and builds it (schematic, NPCs, generators, holograms,
  `remove-holograms`) via `upgradeBunkerWorld`. After #14 it loads the bunker first and rejects unknown
  or already-owned levels.
- `/bunkeradmin upgrade <level>` applies a level to the preview only (nothing saved).
- `/bunker upgrade` no longer exists (moved in df04356; leftovers removed by #17).

## Threading
Everything runs on the server thread. Async only: `World#getChunkAtAsync` (NPC, generator and
world-setup callbacks hop back with `TaskService.delay(1, ...)`) and the AxVaults
`VaultManager.getPlayer` future (moved back to the main thread by #12). File IO (bunkers.yml, slime
saves) is synchronous on the main thread.

## Lifecycle
- Enable: as above. After #13 it also removes leftover clones; after #15 it recounts bunkers.
- Disable: removes the NPC clones (after #13: NPC and hologram clones, plus a sweep) and calls
  `unregisterListener`.
- `/bunkeradmin reload`: reloads config.yml and bunkers.yml from disk (after #15 also recounts). It
  doesn't touch loaded worlds or their clones.
