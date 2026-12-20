package me.remag501.bunker.runtime;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The runtime clones (NPCs, holograms) the plugin has spawned in each bunker world this session.
 *
 * <p>Each clone has a slot, keyed by world and a template key. A slot is first <em>reserved</em>
 * (synchronously, when the spawn is requested) and later <em>confirmed</em> with the spawned
 * handle. Reserving a slot that is already reserved or filled returns {@code null}, which makes
 * spawning idempotent per bunker. Releasing a world (teardown) invalidates its reservations, so a
 * spawn that finishes after the world was torn down is told to remove what it just created.
 *
 * <p>Plain Java with no Bukkit types so it can be unit tested. Not thread-safe: use it from the
 * server thread only.
 *
 * @param <H> the handle stored for a spawned clone (e.g. a Citizens NPC or a hologram name)
 */
public final class SessionCloneRegistry<H> {

    /** A claim on one slot; only the current reservation of a slot can be confirmed. */
    public static final class Reservation {
        private final String world;
        private final String key;

        private Reservation(String world, String key) {
            this.world = world;
            this.key = key;
        }

        public String world() {
            return world;
        }

        public String key() {
            return key;
        }
    }

    private static final class Slot<H> {
        private final Reservation reservation;
        private H handle;

        private Slot(Reservation reservation) {
            this.reservation = reservation;
        }
    }

    private final Map<String, Map<String, Slot<H>>> worlds = new HashMap<>();

    /**
     * Claims the slot for {@code key} in {@code world}.
     *
     * @return the reservation, or {@code null} if the slot is already reserved or filled (spawning
     *         again would create a duplicate)
     */
    public Reservation reserve(String world, String key) {
        Map<String, Slot<H>> slots = worlds.computeIfAbsent(normalize(world), w -> new LinkedHashMap<>());
        if (slots.containsKey(key)) {
            return null;
        }
        Reservation reservation = new Reservation(world, key);
        slots.put(key, new Slot<>(reservation));
        return reservation;
    }

    /** True while {@code reservation} still owns its slot (not released, cancelled or replaced). */
    public boolean isCurrent(Reservation reservation) {
        return slotFor(reservation) != null;
    }

    /**
     * Records the spawned clone for a reservation.
     *
     * @return false if the reservation is no longer current (its world was torn down meanwhile);
     *         the caller must then remove {@code handle} itself, or it would be orphaned
     */
    public boolean confirm(Reservation reservation, H handle) {
        Slot<H> slot = slotFor(reservation);
        if (slot == null) {
            return false;
        }
        slot.handle = handle;
        return true;
    }

    /** Frees a reservation whose spawn failed, so a later request can try again. */
    public void cancel(Reservation reservation) {
        Slot<H> slot = slotFor(reservation);
        if (slot != null) {
            removeSlot(reservation.world, reservation.key);
        }
    }

    /** The confirmed clone in a slot, or {@code null} if the slot is empty or only reserved. */
    public H get(String world, String key) {
        Map<String, Slot<H>> slots = worlds.get(normalize(world));
        Slot<H> slot = slots == null ? null : slots.get(key);
        return slot == null ? null : slot.handle;
    }

    /** Empties one slot. Returns its confirmed clone (to remove), or {@code null}. */
    public H forget(String world, String key) {
        Slot<H> slot = removeSlot(world, key);
        return slot == null ? null : slot.handle;
    }

    /** Empties every slot of {@code world}. Returns the confirmed clones, which the caller removes. */
    public List<H> release(String world) {
        Map<String, Slot<H>> slots = worlds.remove(normalize(world));
        return handlesOf(slots);
    }

    /** Empties every slot of every world. Returns the confirmed clones, which the caller removes. */
    public List<H> releaseAll() {
        List<H> handles = new ArrayList<>();
        for (Map<String, Slot<H>> slots : worlds.values()) {
            handles.addAll(handlesOf(slots));
        }
        worlds.clear();
        return handles;
    }

    /** Every confirmed clone in every world. */
    public List<H> handles() {
        List<H> handles = new ArrayList<>();
        for (Map<String, Slot<H>> slots : worlds.values()) {
            handles.addAll(handlesOf(slots));
        }
        return handles;
    }

    private Slot<H> slotFor(Reservation reservation) {
        if (reservation == null) {
            return null;
        }
        Map<String, Slot<H>> slots = worlds.get(normalize(reservation.world));
        Slot<H> slot = slots == null ? null : slots.get(reservation.key);
        return slot != null && slot.reservation == reservation ? slot : null;
    }

    private Slot<H> removeSlot(String world, String key) {
        String normalized = normalize(world);
        Map<String, Slot<H>> slots = worlds.get(normalized);
        if (slots == null) {
            return null;
        }
        Slot<H> slot = slots.remove(key);
        if (slots.isEmpty()) {
            worlds.remove(normalized);
        }
        return slot;
    }

    private List<H> handlesOf(Map<String, Slot<H>> slots) {
        List<H> handles = new ArrayList<>();
        if (slots == null) {
            return handles;
        }
        for (Slot<H> slot : slots.values()) {
            if (slot.handle != null) {
                handles.add(slot.handle);
            }
        }
        return handles;
    }

    private static String normalize(String world) {
        return world.toLowerCase(Locale.ROOT);
    }
}
