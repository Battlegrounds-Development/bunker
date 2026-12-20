package me.remag501.bunker.runtime;

import me.remag501.bunker.runtime.OwnedCloneReconciler.NpcSnapshot;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OwnedCloneReconcilerTest {

    private static final Set<Integer> TEMPLATE_IDS = Set.of(25);
    private static final Set<String> TEMPLATE_NAMES = Set.of("Shopkeeper");

    @Test
    void bunkerWorldNames() {
        assertTrue(OwnedCloneReconciler.isBunkerWorld("bunker_0"));
        assertTrue(OwnedCloneReconciler.isBunkerWorld("bunker_42"));
        assertTrue(OwnedCloneReconciler.isBunkerWorld("bunker_preview"));
        assertFalse(OwnedCloneReconciler.isBunkerWorld("bunker_template"), "the template world is not a bunker");
        assertFalse(OwnedCloneReconciler.isBunkerWorld("world"));
        assertFalse(OwnedCloneReconciler.isBunkerWorld(null));
    }

    @Test
    void hologramCloneNamesMapToTheirWorld() {
        assertEquals("bunker_3", OwnedCloneReconciler.hologramWorld("bunker_3_test"));
        assertEquals("bunker_10", OwnedCloneReconciler.hologramWorld("bunker_10_test_moved"));
        assertEquals("bunker_preview", OwnedCloneReconciler.hologramWorld("bunker_preview_test"));
        assertNull(OwnedCloneReconciler.hologramWorld("test"));
        assertNull(OwnedCloneReconciler.hologramWorld("bunker_template_test"));
        assertNull(OwnedCloneReconciler.hologramWorld("bunker_3"));
    }

    @Test
    void startupRemovesEveryMarkedCloneButNeverTheTemplate() {
        List<NpcSnapshot> npcs = List.of(
                new NpcSnapshot(25, "Shopkeeper", null, "bunker_template"),   // template
                new NpcSnapshot(101, "Shopkeeper", "bunker_1", null),         // saved clone, world not loaded
                new NpcSnapshot(102, "Shopkeeper", "bunker_2", "bunker_2"));  // saved clone, respawned

        assertEquals(List.of(101, 102),
                OwnedCloneReconciler.orphanNpcs(npcs, Set.of(), TEMPLATE_IDS, TEMPLATE_NAMES, null));
    }

    @Test
    void trackedClonesAreKept() {
        List<NpcSnapshot> npcs = List.of(
                new NpcSnapshot(101, "Shopkeeper", "bunker_1", "bunker_1"),
                new NpcSnapshot(102, "Shopkeeper", "bunker_1", "bunker_1"));

        assertEquals(List.of(102),
                OwnedCloneReconciler.orphanNpcs(npcs, Set.of(101), TEMPLATE_IDS, TEMPLATE_NAMES, null));
    }

    @Test
    void legacyUnmarkedCloneIsRecognisedByTemplateNameInABunkerWorld() {
        // Clones from before the marker: same name as the template, standing in a bunker world.
        NpcSnapshot legacy = new NpcSnapshot(90, "Shopkeeper", null, "bunker_4");
        assertEquals(List.of(90),
                OwnedCloneReconciler.orphanNpcs(List.of(legacy), Set.of(), TEMPLATE_IDS, TEMPLATE_NAMES, "bunker_4"));
    }

    @Test
    void unrelatedNpcsAreNeverTouched() {
        List<NpcSnapshot> npcs = List.of(
                new NpcSnapshot(5, "Guide", null, "bunker_4"),           // other NPC in a bunker, other name
                new NpcSnapshot(6, "Shopkeeper", null, "spawn"),         // same name, not in a bunker
                new NpcSnapshot(7, "Shopkeeper", null, "bunker_template"),
                new NpcSnapshot(8, "Shopkeeper", null, null));           // world unknown

        assertTrue(OwnedCloneReconciler.orphanNpcs(npcs, Set.of(), TEMPLATE_IDS, TEMPLATE_NAMES, null).isEmpty());
    }

    @Test
    void perWorldReconcileOnlyTouchesThatWorld() {
        List<NpcSnapshot> npcs = List.of(
                new NpcSnapshot(101, "Shopkeeper", "bunker_1", "bunker_1"),
                new NpcSnapshot(102, "Shopkeeper", "BUNKER_2", null));

        assertEquals(List.of(102),
                OwnedCloneReconciler.orphanNpcs(npcs, Set.of(), TEMPLATE_IDS, TEMPLATE_NAMES, "bunker_2"));
    }

    @Test
    void hologramOrphans() {
        List<String> names = List.of("test", "bunker_1_test", "bunker_1_test_moved", "bunker_2_test", "lobby_board");

        assertEquals(List.of("bunker_1_test_moved", "bunker_2_test"),
                OwnedCloneReconciler.orphanHolograms(names, Set.of("bunker_1_test"), Set.of("test"), null));
        assertEquals(List.of("bunker_2_test"),
                OwnedCloneReconciler.orphanHolograms(names, Set.of(), Set.of("test"), "bunker_2"));
    }

    @Test
    void hologramTemplateWithABunkerLikeNameIsKept() {
        assertTrue(OwnedCloneReconciler.orphanHolograms(List.of("bunker_1_sign"), Set.of(),
                Set.of("bunker_1_sign"), null).isEmpty());
    }
}
