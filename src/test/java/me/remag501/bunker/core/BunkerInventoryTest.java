package me.remag501.bunker.core;

import me.remag501.bunker.core.BunkerInventory.Summary;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BunkerInventoryTest {

    @Test
    void parsesBunkerWorldNamesOnly() {
        assertEquals(OptionalInt.of(0), BunkerInventory.indexOf("bunker_0"));
        assertEquals(OptionalInt.of(12), BunkerInventory.indexOf("bunker_12.slime"));
        assertTrue(BunkerInventory.indexOf("bunker_preview").isEmpty());
        assertTrue(BunkerInventory.indexOf("bunker_template.slime").isEmpty());
        assertTrue(BunkerInventory.indexOf("bunker_99999999999").isEmpty());
        assertTrue(BunkerInventory.indexOf(null).isEmpty());
        assertEquals(Set.of(0, 2), BunkerInventory.indicesOf(List.of("bunker_0.slime", "bunker_template.slime", "bunker_2.slime", "notes.txt")));
    }

    @Test
    void oldAddBugIsCorrected() {
        // `/ba add 5` before #15: totalBunkers said 5 but only bunker_0 was created.
        Summary summary = BunkerInventory.summarize(Set.of(0), Map.of());
        assertEquals(1, summary.total());
        assertEquals(1, summary.free());
    }

    @Test
    void playersOnMissingWorldsAreReportedAndNotCounted() {
        Map<String, String> assignments = new LinkedHashMap<>();
        assignments.put("alice", "bunker_0.slime");
        assignments.put("bob", "bunker_1.slime");   // world never created
        assignments.put("carol", "bunker_0");       // duplicate owner of bunker_0 counts once
        Summary summary = BunkerInventory.summarize(Set.of(0, 2), assignments);

        assertEquals(2, summary.total());
        assertEquals(1, summary.assigned());
        assertEquals(1, summary.free());
        assertEquals(List.of("bob"), summary.missingWorlds());
    }

    @Test
    void neverAssignsAWorldThatDoesNotExist() {
        // totalBunkers used to say 3 while only bunker_0 existed; the counter handed out bunker_1.
        assertEquals(OptionalInt.empty(), BunkerInventory.nextToAssign(Set.of(0), List.of("bunker_0.slime")));
        assertEquals(OptionalInt.of(0), BunkerInventory.nextToAssign(Set.of(0), List.of()));
    }

    @Test
    void assignsTheLowestFreeExistingWorld() {
        assertEquals(OptionalInt.of(3),
                BunkerInventory.nextToAssign(Set.of(0, 1, 3, 4), List.of("bunker_0.slime", "bunker_1.slime")));
        // A gap left by a missing world is skipped, and a missing world that someone owns is never handed out again.
        assertEquals(OptionalInt.of(4),
                BunkerInventory.nextToAssign(Set.of(0, 1, 3, 4), List.of("bunker_0.slime", "bunker_1.slime", "bunker_3.slime", "bunker_2.slime")));
    }

    @Test
    void createsTheLowestMissingIndex() {
        assertEquals(0, BunkerInventory.nextToCreate(Set.of()));
        assertEquals(3, BunkerInventory.nextToCreate(Set.of(0, 1, 2)));
        // bunker_1 is missing (e.g. bob's world from the old add bug): create it again.
        assertEquals(1, BunkerInventory.nextToCreate(Set.of(0, 2)));
    }
}
