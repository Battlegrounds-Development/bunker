package me.remag501.bunker.runtime;

import me.remag501.bunker.runtime.SessionCloneRegistry.Reservation;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SessionCloneRegistryTest {

    private final SessionCloneRegistry<String> registry = new SessionCloneRegistry<>();

    @Test
    void secondSpawnRequestForTheSameSlotIsRefused() {
        Reservation first = registry.reserve("bunker_1", "main#0:25");
        assertNotNull(first);
        // Bootstrap requested again while the first spawn still waits for its chunk.
        assertNull(registry.reserve("bunker_1", "main#0:25"));

        assertTrue(registry.confirm(first, "npc-100"));
        // And again after it spawned.
        assertNull(registry.reserve("bunker_1", "main#0:25"));
        assertEquals(List.of("npc-100"), registry.handles());
    }

    @Test
    void slotsAreSeparatePerWorldAndKey() {
        assertNotNull(registry.reserve("bunker_1", "main#0:25"));
        assertNotNull(registry.reserve("bunker_2", "main#0:25"));
        assertNotNull(registry.reserve("bunker_1", "farm#0:25"));
    }

    @Test
    void worldNamesAreCaseInsensitive() {
        assertNotNull(registry.reserve("bunker_1", "k"));
        assertNull(registry.reserve("BUNKER_1", "k"));
    }

    @Test
    void spawnThatFinishesAfterTeardownMustBeRemovedByTheCaller() {
        Reservation pending = registry.reserve("bunker_1", "main#0:25");
        // The world unloads before the chunk callback runs.
        assertEquals(List.of(), registry.release("bunker_1"));

        assertFalse(registry.isCurrent(pending));
        assertFalse(registry.confirm(pending, "late-npc"), "late spawn must not be tracked");
        assertTrue(registry.handles().isEmpty());
    }

    @Test
    void oldReservationCannotFillASlotReservedAgainAfterReload() {
        Reservation beforeUnload = registry.reserve("bunker_1", "k");
        registry.release("bunker_1");
        Reservation afterReload = registry.reserve("bunker_1", "k");
        assertNotNull(afterReload);

        assertFalse(registry.confirm(beforeUnload, "stale"));
        assertTrue(registry.confirm(afterReload, "fresh"));
        assertEquals(List.of("fresh"), registry.handles());
    }

    @Test
    void releaseReturnsOnlyThatWorldsClones() {
        registry.confirm(registry.reserve("bunker_1", "a"), "one-a");
        registry.confirm(registry.reserve("bunker_1", "b"), "one-b");
        registry.confirm(registry.reserve("bunker_2", "a"), "two-a");

        assertEquals(List.of("one-a", "one-b"), registry.release("bunker_1"));
        assertEquals(List.of("two-a"), registry.handles());
        assertEquals(List.of("two-a"), registry.releaseAll());
        assertTrue(registry.handles().isEmpty());
    }

    @Test
    void cancelledReservationCanBeRetried() {
        Reservation failed = registry.reserve("bunker_1", "k");
        registry.cancel(failed);
        assertNotNull(registry.reserve("bunker_1", "k"));
    }

    @Test
    void forgetEmptiesOneSlot() {
        registry.confirm(registry.reserve("bunker_1", "bunker_1_test"), "bunker_1_test");
        assertEquals("bunker_1_test", registry.get("bunker_1", "bunker_1_test"));
        assertEquals("bunker_1_test", registry.forget("bunker_1", "bunker_1_test"));
        assertNull(registry.get("bunker_1", "bunker_1_test"));
        assertNotNull(registry.reserve("bunker_1", "bunker_1_test"));
    }
}
