package io.mikaple.crythst.api.world;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionMicroPlanTest {
    @Test
    void defaultsSeparatePhasesAcrossSubSteps() {
        final RegionMicroPlan plan = RegionMicroPlan.defaults();
        assertEquals(4, plan.subSteps());
        assertEquals(List.of(RegionTickPhase.ENTITY), plan.phasesAt(0));
        assertEquals(List.of(RegionTickPhase.BLOCK_ENTITY), plan.phasesAt(1));
        assertEquals(List.of(RegionTickPhase.RANDOM), plan.phasesAt(2));
        assertTrue(plan.phasesAt(3).isEmpty());
    }

    @Test
    void stepsWrapInBothDirections() {
        final RegionMicroPlan plan = RegionMicroPlan.defaults();
        assertTrue(plan.phasesAt(-1).isEmpty());
        assertEquals(List.of(RegionTickPhase.BLOCK_ENTITY), plan.phasesAt(5));
        assertEquals(List.of(RegionTickPhase.ENTITY), plan.phasesAt(-8));
    }

    @Test
    void reorderingKeepsOffsets() {
        final RegionMicroPlan reordered = RegionMicroPlan.defaults().withOrder(List.of(
                RegionTickPhase.RANDOM, RegionTickPhase.ENTITY, RegionTickPhase.BLOCK_ENTITY));
        assertEquals(List.of(RegionTickPhase.RANDOM,
                RegionTickPhase.ENTITY, RegionTickPhase.BLOCK_ENTITY), reordered.order());
        assertEquals(0, reordered.offset(RegionTickPhase.ENTITY));
        assertEquals(1, reordered.offset(RegionTickPhase.BLOCK_ENTITY));
        assertEquals(2, reordered.offset(RegionTickPhase.RANDOM));
        assertEquals(List.of(RegionTickPhase.ENTITY), reordered.phasesAt(0));
    }

    @Test
    void shrinkingSubStepsReducesOffsetsModuloTheNewCycle() {
        final RegionMicroPlan plan = RegionMicroPlan.defaults().withSubSteps(2);
        assertEquals(2, plan.subSteps());
        assertEquals(List.of(RegionTickPhase.ENTITY, RegionTickPhase.RANDOM), plan.phasesAt(0));
        assertEquals(List.of(RegionTickPhase.BLOCK_ENTITY), plan.phasesAt(1));
    }

    @Test
    void offsetCanAddAPhaseThatWasNotInThePlan() {
        final RegionMicroPlan plan = RegionMicroPlan.defaults()
                .withOffset(RegionTickPhase.BLOCK, 3)
                .withOffset(RegionTickPhase.FLUID, 2);
        assertTrue(plan.contains(RegionTickPhase.BLOCK));
        assertEquals(3, plan.offset(RegionTickPhase.BLOCK));
        assertEquals(List.of(RegionTickPhase.RANDOM, RegionTickPhase.FLUID), plan.phasesAt(2));
    }

    @Test
    void rejectsInvalidPlans() {
        assertThrows(IllegalArgumentException.class,
                () -> new RegionMicroPlan(List.of(), 4, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new RegionMicroPlan(List.of(RegionTickPhase.ENTITY), 0, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new RegionMicroPlan(List.of(RegionTickPhase.ENTITY), 65, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new RegionMicroPlan(List.of(RegionTickPhase.ENTITY,
                        RegionTickPhase.ENTITY), 4, Map.of()));
        assertThrows(IllegalArgumentException.class,
                () -> new RegionMicroPlan(List.of(RegionTickPhase.ENTITY), 4,
                        Map.of(RegionTickPhase.ENTITY, 4)));
        assertThrows(IllegalArgumentException.class,
                () -> RegionMicroPlan.defaults().withSubSteps(0));
    }

    @Test
    void describeMentionsOrderAndOffsets() {
        final String text = RegionMicroPlan.defaults().describe();
        assertTrue(text.contains("substeps=4"));
        assertTrue(text.contains("entity=0"));
        assertTrue(text.contains("random=2"));
        assertFalse(text.contains("vanilla-owned"));
    }

    @Test
    void phasesParseFromCommandsAndIdsAreStable() {
        assertEquals(RegionTickPhase.ENTITY, RegionTickPhase.parse("ENTITY"));
        assertEquals(RegionTickPhase.BLOCK_ENTITY, RegionTickPhase.parse("block_entity"));
        assertThrows(IllegalArgumentException.class, () -> RegionTickPhase.parse("nope"));
        assertTrue(RegionTickPhase.ENTITY.executable());
        assertFalse(RegionTickPhase.BLOCK.executable());
    }
}
