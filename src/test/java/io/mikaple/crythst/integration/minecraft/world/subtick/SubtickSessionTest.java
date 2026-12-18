package io.mikaple.crythst.integration.minecraft.world.subtick;

import io.mikaple.crythst.api.world.RegionBounds;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SubtickSessionTest {
    private static final RegionBounds BOUNDS = new RegionBounds(0, 0, 16, 16, 0, 16);

    @Test
    void liveSnapshotIsReplacedByTheNextStep() {
        final SubtickSession session = new SubtickSession("r", BOUNDS, true);
        session.beginUpdate(100L);
        assertTrue(session.record(SubtickKind.NEIGHBOR, pos(1, 2, 3), null, "stone",
                "neighbor", 0, "orientation=DOWN"));
        assertTrue(session.record(SubtickKind.SHAPE, pos(4, 5, 6), pos(1, 2, 3), "wire",
                "shape", 3, "flags=3"));
        assertEquals(2, session.eventCount());
        assertEquals(0, session.events().get(0).sequence());
        assertEquals(1, session.events().get(1).sequence());
        assertEquals("shape", session.events().get(1).phase());
        assertEquals(3, session.events().get(1).depth());
        assertEquals("flags=3", session.events().get(1).detail());
        assertEquals(1L, session.update());
        assertEquals(100L, session.gameTime());

        session.beginUpdate(101L);
        assertEquals(0, session.eventCount());
        assertEquals(2L, session.update());
        assertEquals(101L, session.gameTime());
        assertTrue(session.events().isEmpty());
    }

    @Test
    void outOfBoundsAndInactiveSessionsIgnoreEvents() {
        final SubtickSession session = new SubtickSession("r", BOUNDS, false);
        session.beginUpdate(1L);
        assertFalse(session.record(SubtickKind.NEIGHBOR, pos(99, 1, 1), null, "a",
                "neighbor", 0, ""));
        assertTrue(session.record(SubtickKind.NEIGHBOR, pos(1, 1, 1), null, "a",
                "neighbor", 0, ""));
        session.deactivate();
        assertFalse(session.record(SubtickKind.NEIGHBOR, pos(1, 1, 1), null, "a",
                "neighbor", 0, ""));
        assertFalse(session.active());
    }

    @Test
    void eachUpdateBeginReplacesThePreviousLiveSnapshot() {
        final SubtickSession session = new SubtickSession("r", BOUNDS, false);
        session.beginUpdate(5L);
        assertTrue(session.record(SubtickKind.SET_BLOCK, pos(1, 1, 1), null, "stone",
                "set_block", 0, "old=air new=stone"));
        assertEquals(1L, session.update());
        session.beginUpdate(5L);
        assertEquals(2L, session.update());
        assertTrue(session.events().isEmpty());
    }

    @Test
    void autoStepDefaultsAndTiming() {
        final SubtickSession session = new SubtickSession("r", BOUNDS, false);
        assertFalse(session.autoStepEnabled());
        assertEquals(100, session.autoDelayMillis());
        assertTrue(session.autoStopOnBlockChange());
        assertTrue(session.autoNextTick());
        assertFalse(session.pollAutoStep(1_000_000_000L));

        session.setAutoStep(true);
        assertTrue(session.pollAutoStep(1_000_000_000L));
        assertFalse(session.pollAutoStep(1_050_000_000L));
        assertTrue(session.pollAutoStep(1_100_000_000L));

        session.setAutoDelayMillis(250);
        session.setAutoStopOnBlockChange(false);
        session.setAutoNextTick(false);
        assertFalse(session.autoNextTick());
        assertTrue(session.pollAutoStep(1_150_000_000L));
        assertFalse(session.pollAutoStep(1_399_000_000L));
        assertTrue(session.pollAutoStep(1_400_000_000L));
        assertFalse(session.autoStopOnBlockChange());

        session.setAutoStep(false);
        assertFalse(session.pollAutoStep(2_000_000_000L));
    }

    @Test
    void everyUpdateKindHasAnExplicitDistinctPhaseId() {
        final java.util.Set<String> phases = new java.util.HashSet<>();
        for (SubtickKind kind : SubtickKind.values()) {
            assertTrue(phases.add(kind.phaseId()), "duplicate phase for " + kind);
        }
        assertEquals("scheduled_block", SubtickKind.SCHEDULED_BLOCK.phaseId());
        assertEquals("scheduled_fluid", SubtickKind.SCHEDULED_FLUID.phaseId());
        assertEquals("neighbor_update", SubtickKind.NEIGHBOR.phaseId());
        assertEquals("shape_update", SubtickKind.SHAPE.phaseId());
        assertEquals("set_block", SubtickKind.SET_BLOCK.phaseId());
        assertEquals("block_event", SubtickKind.BLOCK_EVENT.phaseId());
        assertEquals("entity_tick", SubtickKind.ENTITY_TICK.phaseId());
        assertEquals("block_entity_tick", SubtickKind.BLOCK_ENTITY_TICK.phaseId());
    }

    private static BlockPos pos(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }
}
