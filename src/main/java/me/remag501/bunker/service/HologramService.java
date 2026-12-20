package me.remag501.bunker.service;

import eu.decentsoftware.holograms.api.DHAPI;
import eu.decentsoftware.holograms.api.holograms.Hologram;
import me.remag501.bunker.core.BunkerInstance;
import me.remag501.bunker.runtime.OwnedCloneReconciler;
import me.remag501.bunker.runtime.SessionCloneRegistry;
import org.bukkit.Location;
import org.bukkit.World;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;
import java.util.logging.Logger;

/**
 * Clones the template holograms into each bunker world and makes sure none are left behind.
 *
 * <p>Clones are named {@code <world>_<name>}, created as temporary (never saved by DecentHolograms)
 * and tracked by name per world, so teardown doesn't depend on the owner or the current config.
 */
public class HologramService {

    private final Logger logger;
    private final Supplier<Set<String>> templateHologramNames;
    private final SessionCloneRegistry<String> clones = new SessionCloneRegistry<>();

    public HologramService(Logger logger, Supplier<Set<String>> templateHologramNames) {
        this.logger = logger;
        this.templateHologramNames = templateHologramNames;
    }

    /**
     * Bootstrap holograms for a world session. Clones templates into world-specific names. A clone
     * that is already tracked and still exists is left as is.
     */
    public void addHologram(BunkerInstance bunkerInstance, World world) {
        List<BunkerInstance.HologramInfo> holograms = bunkerInstance.getHolograms();
        if (holograms == null || holograms.isEmpty()) return;

        String worldName = world.getName();
        for (BunkerInstance.HologramInfo info : holograms) {
            if (info.location == null) continue;
            String cloneName = worldName + "_" + info.name;

            Hologram existingClone = DHAPI.getHologram(cloneName);
            if (existingClone != null && clones.get(worldName, cloneName) != null) {
                continue; // already spawned this session
            }

            Hologram template = DHAPI.getHologram(info.type);
            if (template == null) {
                logger.warning("Template hologram '" + info.type + "' not found. Skipping.");
                continue;
            }

            clones.forget(worldName, cloneName);
            if (existingClone != null) {
                existingClone.delete();
            }

            // Copy: info.location is the shared config template and must not carry a world
            Location targetLocation = info.location.clone();
            targetLocation.setWorld(world);

            SessionCloneRegistry.Reservation reservation = clones.reserve(worldName, cloneName);
            Hologram clone = template.clone(cloneName, targetLocation, true); // temp: not saved to file
            clone.enable();
            clones.confirm(reservation, cloneName);

            logger.info("Cloned hologram '" + info.name + "' as '" + cloneName + "' at " + targetLocation);
        }
    }

    /**
     * Remove all hologram clones of this world: every tracked one, then any untracked bunker clone
     * of that world.
     */
    public void removeSessionHolograms(String worldName) {
        List<String> tracked = clones.release(worldName);
        tracked.forEach(this::removeHologram);
        removeOrphans(worldName);
    }

    /** Remove every hologram clone in every world (on disable). */
    public void removeAllSessionHolograms() {
        clones.releaseAll().forEach(this::removeHologram);
        removeOrphans(null);
    }

    /**
     * Removes holograms that are marked for removal in the bunker instance (different from removing bootstrapped holograms on world unload)
     */
    public void removeRemovalHolograms(BunkerInstance bunkerInstance, String worldName) {
        List<String> holograms = bunkerInstance.getRemoveHolograms();
        if (holograms == null) return;
        for (String hologramName : holograms) {
            String cloneName = worldName + "_" + hologramName;
            clones.forget(worldName, cloneName);
            removeHologram(cloneName);
        }
    }

    /**
     * Removes bunker hologram clones ({@code bunker_<n>_<name>}) that aren't tracked this session.
     *
     * @param onlyWorld only clones of this bunker world, or null for all
     * @return how many were removed
     */
    public int removeOrphans(String onlyWorld) {
        Set<String> names = new HashSet<>();
        for (Hologram hologram : Hologram.getCachedHolograms()) {
            names.add(hologram.getName());
        }
        List<String> orphans = OwnedCloneReconciler.orphanHolograms(names, new HashSet<>(clones.handles()),
                templateHologramNames.get(), onlyWorld);
        for (String name : orphans) {
            logger.warning("Removing untracked bunker hologram clone " + name);
            removeHologram(name);
        }
        return orphans.size();
    }

    private void removeHologram(String hologramName) {
        try {
            Hologram hologram = DHAPI.getHologram(hologramName);
            if (hologram != null) {
                hologram.delete();
            }
        } catch (RuntimeException e) {
            logger.warning("Failed to remove hologram " + hologramName + ": " + e.getMessage());
        }
    }

}
