package me.remag501.bunker.core;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Bunker counting rules, derived from the bunker worlds that exist on disk
 * ({@code slime_worlds/bunker_<n>.slime}) and the assignments in {@code bunkers.yml}.
 *
 * <p>The stored {@code totalBunkers}/{@code assignedBunkers} are only a record of this result: no
 * path may count a bunker whose world doesn't exist, or hand out a world that doesn't exist.
 * Plain Java so it can be unit tested.
 */
public final class BunkerInventory {

    private static final Pattern BUNKER_WORLD = Pattern.compile("bunker_(\\d+)(?:\\.slime)?", Pattern.CASE_INSENSITIVE);

    /**
     * @param total     bunker worlds that exist
     * @param assigned  existing bunker worlds owned by a player
     * @param free      existing bunker worlds nobody owns
     * @param missingWorlds bunkers.yml entries (player key) whose world doesn't exist
     */
    public record Summary(int total, int assigned, int free, List<String> missingWorlds) {
    }

    private BunkerInventory() {
    }

    /** {@code bunker_7} or {@code bunker_7.slime} → 7; anything else (preview, template) → empty. */
    public static OptionalInt indexOf(String worldName) {
        if (worldName == null) {
            return OptionalInt.empty();
        }
        Matcher matcher = BUNKER_WORLD.matcher(worldName.trim());
        if (!matcher.matches()) {
            return OptionalInt.empty();
        }
        try {
            return OptionalInt.of(Integer.parseInt(matcher.group(1)));
        } catch (NumberFormatException e) {
            return OptionalInt.empty(); // more digits than an int
        }
    }

    /** Bunker indices among file or world names; other names are ignored. */
    public static Set<Integer> indicesOf(Collection<String> names) {
        Set<Integer> indices = new TreeSet<>();
        for (String name : names) {
            indexOf(name).ifPresent(indices::add);
        }
        return indices;
    }

    /** The lowest existing bunker nobody owns, or empty if every existing bunker is owned. */
    public static OptionalInt nextToAssign(Set<Integer> existing, Collection<String> assignedWorlds) {
        Set<Integer> owned = indicesOf(assignedWorlds);
        return new TreeSet<>(existing).stream()
                .filter(index -> !owned.contains(index))
                .mapToInt(Integer::intValue)
                .findFirst();
    }

    /**
     * The index for the next new bunker world: the lowest one with no world. This also re-creates
     * the world of a player whose bunker went missing.
     */
    public static int nextToCreate(Set<Integer> taken) {
        int index = 0;
        while (taken.contains(index)) {
            index++;
        }
        return index;
    }

    /**
     * Counts bunkers from the worlds that exist.
     *
     * @param existing    indices of the bunker worlds on disk
     * @param assignments bunkers.yml player key → stored world name
     */
    public static Summary summarize(Set<Integer> existing, Map<String, String> assignments) {
        Set<Integer> owned = new HashSet<>();
        List<String> missing = new ArrayList<>();
        for (Map.Entry<String, String> entry : assignments.entrySet()) {
            OptionalInt index = indexOf(entry.getValue());
            if (index.isPresent() && existing.contains(index.getAsInt())) {
                owned.add(index.getAsInt());
            } else {
                missing.add(entry.getKey());
            }
        }
        int total = existing.size();
        return new Summary(total, owned.size(), total - owned.size(), missing);
    }
}
