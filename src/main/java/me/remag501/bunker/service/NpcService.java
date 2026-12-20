package me.remag501.bunker.service;

import me.remag501.core.api.task.TaskService;
import me.remag501.bunker.BunkerPlugin;
import me.remag501.bunker.core.BunkerInstance;
import me.remag501.bunker.runtime.OwnedCloneReconciler;
import me.remag501.bunker.runtime.OwnedCloneReconciler.NpcSnapshot;
import me.remag501.bunker.runtime.SessionCloneRegistry;
import me.remag501.bunker.runtime.SessionCloneRegistry.Reservation;
import net.citizensnpcs.api.CitizensAPI;
import net.citizensnpcs.api.npc.NPC;
import net.citizensnpcs.api.npc.NPCRegistry;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Spawns the per-bunker clones of the template NPCs and makes sure none are left behind.
 *
 * <p>Every clone is tracked in a {@link SessionCloneRegistry} (one slot per bunker world, level and
 * template entry, so spawning is idempotent), marked with {@link #OWNER_KEY} and excluded from
 * Citizens' saves. {@link #removeOrphans(String)} removes any bunker clone that isn't tracked.
 */
public class NpcService {

    /** Citizens metadata key on every bunker clone; the value is the bunker world name. */
    public static final String OWNER_KEY = "bgsbunker-world";

    private static final int MAX_WORLD_WAIT_ATTEMPTS = 100;

    private final TaskService taskService;
    private final Logger logger;
    private final Supplier<Set<Integer>> templateNpcIds;
    private final SessionCloneRegistry<NPC> clones = new SessionCloneRegistry<>();

    public NpcService(TaskService taskService, Logger logger, Supplier<Set<Integer>> templateNpcIds) {
        this.taskService = taskService;
        this.logger = logger;
        this.templateNpcIds = templateNpcIds;
    }

    /**
     * Spawns the NPC clones of {@code bunkerInstance} in {@code worldName}. Calling it again for the
     * same world and level does nothing while the earlier clones are still tracked.
     */
    public void addNpc(String worldName, BunkerInstance bunkerInstance) {
        List<BunkerInstance.NPCInfo> npcs = bunkerInstance.getNpcs();
        if (npcs == null || npcs.isEmpty()) return;

        // Reserve the slots now, synchronously: the spawn itself waits for chunks, and a second call
        // in that window must not spawn the same NPCs again.
        List<Map.Entry<BunkerInstance.NPCInfo, Reservation>> pending = new ArrayList<>();
        for (int i = 0; i < npcs.size(); i++) {
            BunkerInstance.NPCInfo info = npcs.get(i);
            if (info.location == null) continue;
            Reservation reservation = clones.reserve(worldName, slotKey(bunkerInstance, i, info));
            if (reservation != null) {
                pending.add(Map.entry(info, reservation));
            }
        }
        if (pending.isEmpty()) return;

        int[] attempts = {0};
        // One task per world and level: TaskService replaces a task with the same owner and name, so
        // a shared name let a later level cancel an earlier one's spawn.
        String taskName = "npc-spawn-" + worldName + "-" + bunkerInstance.getName();
        taskService.subscribe(BunkerPlugin.SYSTEM_ID, taskName, 0, 20, false, (ticks) -> {
            World world = Bukkit.getWorld(worldName);
            if (world != null) {
                for (Map.Entry<BunkerInstance.NPCInfo, Reservation> entry : pending) {
                    spawnClone(world, entry.getKey(), entry.getValue());
                }
                return true; // Stop the subscription timer
            }

            if (++attempts[0] >= MAX_WORLD_WAIT_ATTEMPTS) {
                logger.warning("NPC spawn timed out for " + worldName);
                pending.forEach(entry -> clones.cancel(entry.getValue()));
                return true;
            }
            return false; // Keep checking
        });
    }

    private void spawnClone(World world, BunkerInstance.NPCInfo info, Reservation reservation) {
        // Copy: info.location is the shared config template. Setting its world in place let
        // two bunkers bootstrapping close together spawn an NPC in the other's world.
        Location loc = info.location.clone();
        loc.setWorld(world);

        // 1. Request the chunk ASYNC first, then 2. jump back to SYNC to modify the world/NPCs
        world.getChunkAtAsync(loc).whenComplete((chunk, error) -> taskService.delay(1, () -> {
            if (!clones.isCurrent(reservation)) {
                return; // the world was torn down while the chunk loaded
            }
            if (error != null || Bukkit.getWorld(world.getName()) != world) {
                logger.warning("Could not spawn NPC " + info.id + " in " + world.getName()
                        + (error != null ? ": " + error.getMessage() : ": world unloaded"));
                clones.cancel(reservation);
                return;
            }

            NPC original = CitizensAPI.getNPCRegistry().getById(info.id);
            if (original == null) {
                logger.warning("Template NPC " + info.id + " not found; no clone spawned in " + world.getName());
                clones.cancel(reservation);
                return;
            }

            NPC clone = original.clone();
            // Never written to Citizens' saves.yml (a saved clone would come back after a restart),
            // and marked so the reconcile can recognise it if it ever survives anyway.
            clone.data().set(NPC.Metadata.SHOULD_SAVE, false);
            clone.data().setPersistent(OWNER_KEY, world.getName());
            clone.spawn(loc);
            clone.teleport(loc, null);
            if (!clones.confirm(reservation, clone)) {
                destroy(clone);
                return;
            }
            logger.info("NPC and Barrier successfully spawned at " + world.getName() + " (id=" + clone.getId() + ")");
        }));
    }

    /**
     * Removes the NPC clones of {@code worldName}: every tracked clone, then any untracked bunker
     * clone of that world (see {@link #removeOrphans(String)}).
     */
    public void removeSessionNpcs(String worldName) {
        List<NPC> tracked = clones.release(worldName);
        tracked.forEach(this::destroy);
        int orphans = removeOrphans(worldName);
        logger.info("Tore down " + tracked.size() + " NPCs (" + orphans + " untracked) for world " + worldName);
    }

    /**
     * Removes every NPC clone in every world. Call on disable so no clone is left registered when
     * Citizens saves.
     */
    public void removeAllSessionNpcs() {
        List<NPC> tracked = clones.releaseAll();
        tracked.forEach(this::destroy);
        int orphans = removeOrphans(null);
        logger.info("Removed " + tracked.size() + " NPC clones (" + orphans + " untracked) on shutdown");
    }

    /**
     * Removes bunker NPC clones that aren't tracked this session: left by a crash, by an older plugin
     * version (which saved clones), or by a spawn that raced a teardown.
     *
     * @param onlyWorld only clones of this bunker world, or null for all
     * @return how many were removed
     */
    public int removeOrphans(String onlyWorld) {
        NPCRegistry registry = CitizensAPI.getNPCRegistry();
        if (registry == null) {
            return 0;
        }

        Set<Integer> templateIds = templateNpcIds.get();
        Set<String> templateNames = new HashSet<>();
        for (int id : templateIds) {
            NPC template = registry.getById(id);
            if (template != null && template.getName() != null) {
                templateNames.add(template.getName());
            }
        }

        Set<Integer> trackedIds = new HashSet<>();
        for (NPC npc : clones.handles()) {
            trackedIds.add(npc.getId());
        }

        Map<Integer, NPC> byId = new HashMap<>();
        List<NpcSnapshot> snapshots = new ArrayList<>();
        for (NPC npc : registry) {
            byId.put(npc.getId(), npc);
            Object marker = npc.data().has(OWNER_KEY) ? npc.data().get(OWNER_KEY) : null;
            snapshots.add(new NpcSnapshot(npc.getId(), npc.getName(),
                    marker == null ? null : marker.toString(), currentWorldName(npc)));
        }

        List<Integer> orphans = OwnedCloneReconciler.orphanNpcs(snapshots, trackedIds, templateIds, templateNames, onlyWorld);
        for (int id : orphans) {
            NPC npc = byId.get(id);
            logger.warning("Removing untracked bunker NPC clone id=" + id + " (" + npc.getName() + ")");
            destroy(npc);
        }
        return orphans.size();
    }

    private static String currentWorldName(NPC npc) {
        try {
            if (npc.isSpawned() && npc.getEntity() != null) {
                return npc.getEntity().getWorld().getName();
            }
            Location stored = npc.getStoredLocation();
            return stored != null && stored.getWorld() != null ? stored.getWorld().getName() : null;
        } catch (RuntimeException e) {
            return null; // e.g. the stored location's world was unloaded
        }
    }

    private void destroy(NPC npc) {
        try {
            npc.destroy(); // despawns and removes it from the registry and Citizens' saves
        } catch (RuntimeException e) {
            logger.warning("Failed to remove NPC " + npc.getId() + ": " + e.getMessage());
        }
    }

    private static String slotKey(BunkerInstance instance, int index, BunkerInstance.NPCInfo info) {
        return instance.getName() + "#" + index + ":" + info.id;
    }
}
