package me.remag501.bunker.runtime;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Decides which NPCs and holograms are bunker clones that nothing tracks (orphans), so they can be
 * removed. Plain Java so the rules can be unit tested without Citizens or DecentHolograms.
 *
 * <p>Ownership rules:
 * <ul>
 *   <li>A bunker world is {@code bunker_<number>} or {@code bunker_preview}. The template world
 *       ({@code bunker_template} by default) is not one.</li>
 *   <li>An NPC is a bunker clone if it carries the owner marker, or (clones made before the marker
 *       existed) it stands in a bunker world and has the same name as a template NPC.</li>
 *   <li>A hologram is a bunker clone if its name is {@code <bunker world>_<name>}.</li>
 *   <li>Templates themselves (configured NPC ids, hologram names) are never orphans.</li>
 * </ul>
 */
public final class OwnedCloneReconciler {

    private static final Pattern BUNKER_WORLD = Pattern.compile("bunker_(?:\\d+|preview)", Pattern.CASE_INSENSITIVE);
    private static final Pattern HOLOGRAM_CLONE = Pattern.compile("^(bunker_(?:\\d+|preview))_.+$", Pattern.CASE_INSENSITIVE);

    /** What the reconcile needs to know about one Citizens NPC. */
    public record NpcSnapshot(int id, String name, String markerWorld, String currentWorld) {
    }

    private OwnedCloneReconciler() {
    }

    /** True for {@code bunker_<number>} and {@code bunker_preview}. */
    public static boolean isBunkerWorld(String worldName) {
        return worldName != null && BUNKER_WORLD.matcher(worldName).matches();
    }

    /** The bunker world a hologram clone belongs to ({@code bunker_3_test} → {@code bunker_3}), or null. */
    public static String hologramWorld(String hologramName) {
        if (hologramName == null) {
            return null;
        }
        Matcher matcher = HOLOGRAM_CLONE.matcher(hologramName);
        return matcher.matches() ? matcher.group(1) : null;
    }

    /** The bunker world an NPC clone belongs to, or null if the NPC isn't a bunker clone. */
    public static String npcWorld(NpcSnapshot npc, Set<Integer> templateIds, Set<String> templateNames) {
        if (templateIds.contains(npc.id())) {
            return null;
        }
        if (npc.markerWorld() != null && !npc.markerWorld().isBlank()) {
            return npc.markerWorld();
        }
        if (isBunkerWorld(npc.currentWorld()) && npc.name() != null && templateNames.contains(npc.name())) {
            return npc.currentWorld();
        }
        return null;
    }

    /**
     * Ids of bunker NPC clones that aren't tracked.
     *
     * @param onlyWorld limit to clones of this bunker world, or null for every world
     */
    public static List<Integer> orphanNpcs(Collection<NpcSnapshot> npcs, Set<Integer> trackedIds,
                                           Set<Integer> templateIds, Set<String> templateNames, String onlyWorld) {
        List<Integer> orphans = new ArrayList<>();
        for (NpcSnapshot npc : npcs) {
            String world = npcWorld(npc, templateIds, templateNames);
            if (world == null || trackedIds.contains(npc.id())) {
                continue;
            }
            if (onlyWorld == null || world.equalsIgnoreCase(onlyWorld)) {
                orphans.add(npc.id());
            }
        }
        return orphans;
    }

    /**
     * Names of bunker hologram clones that aren't tracked.
     *
     * @param onlyWorld limit to clones of this bunker world, or null for every world
     */
    public static List<String> orphanHolograms(Collection<String> hologramNames, Set<String> trackedNames,
                                               Set<String> templateNames, String onlyWorld) {
        List<String> orphans = new ArrayList<>();
        for (String name : hologramNames) {
            String world = hologramWorld(name);
            if (world == null || trackedNames.contains(name) || templateNames.contains(name)) {
                continue;
            }
            if (onlyWorld == null || world.equalsIgnoreCase(onlyWorld)) {
                orphans.add(name);
            }
        }
        return orphans;
    }
}
