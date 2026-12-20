# Decisions

Settled by the owner (2026-12-19) or confirmed in PRs. Don't ask about these again.

## Owner rules for bunker
- **The bunker count must never be wrong.** The plugin tracks it, and no code path may record a bunker
  whose world wasn't created. Count from the world files on disk, never from a counter raised ahead
  of time (#15).
- **NPCs and holograms must never be orphaned or duplicated. Leave no gaps.** Every path that spawns
  a clone must have a matching removal (unload, preview reset, disable, crash). On startup, reconcile
  against tracked state and remove any extras the plugin owns (#13).
- **`/bunker upgrade` is deprecated.** Upgrades are granted with `/bunkeradmin playerupgrade <player>
  <level>` (admins, console or another plugin). Don't reintroduce a player-run upgrade command (#17).

## Cross-plugin rules that apply here
- **`/bgs <sub>` is for ops, the console and plugins only.** `/bgs bunkeradmin` must enforce
  `bunker.admin`, like `/bunkeradmin`. BGSCore enforces it (core fix); `BunkerAdminCommand` also checks
  it in `onCommand` and `onTabComplete` (#17). Every permission fix needs a test that fails without
  the fix.
- **A reload must never halt gameplay.** `/bunkeradmin reload` reloads files only. Loaded bunkers keep
  their clones and pick up new templates on their next load. Don't make reload tear down or re-spawn
  running bunkers.
- **Unused config:** remove settings no code reads rather than wiring them up.
- Vanilla `/team` isn't used on the server.

## Intended behaviours confirmed by PRs
- AxVaults' vault selector opens on the main thread, one tick later if the vault data had to load
  (#12).
- Template `Location`s from config.yml are shared: always `clone()` before `setWorld` (#13).
- Clones are idempotent per bunker world + level + template entry. Clones are never saved by
  Citizens/DecentHolograms (#13).
- Any Citizens NPC in a `bunker_<n>`/`bunker_preview` world with a template NPC's name is a bunker
  clone. If the plugin didn't spawn it this session, it is removed. NPCs with other names are left
  alone (#13).
- Upgrade `remove-holograms` are re-applied on every bunker load (#13).
- New players are assigned on `/bunker`. Starter generators are placed once the world has loaded;
  `outOfBunkers` is sent when no bunker is free (#14).
- `/ba playerupgrade` loads an unloaded bunker, builds the upgrade, then lets it unload again. Unknown
  and already-owned levels are rejected before anything is saved (#14).
- `/ba add N` creates N worlds one every 3 s, counts each only after it's saved, stops on the first
  failure, creates the lowest missing index first, and unloads each new world after setup (#15).
- `totalBunkers`/`assignedBunkers` in bunkers.yml are corrected from the world files on enable and
  `/ba reload` (#15).
- Generator rehydration on world load stays disabled until the NextGens issues are diagnosed
  (AGENTS.md).
- bunkers.yml is keyed by UUID with `bunker_<n>.slime` world names. Don't add legacy (name-keyed)
  fallbacks (AGENTS.md).
- `/ba migrate` is a placeholder ("Migration has not been added yet") and changes nothing.
