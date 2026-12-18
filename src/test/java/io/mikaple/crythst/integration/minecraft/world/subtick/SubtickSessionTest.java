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
        session.beginStep(100L, 1);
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
        assertEquals(1L, session.step());
        assertEquals(100L, session.gameTime());

        session.beginStep(101L, 1);
        assertEquals(0, session.eventCount());
        assertEquals(2L, session.step());
        assertEquals(101L, session.gameTime());
        assertTrue(session.events().isEmpty());
    }

    @Test
    void outOfBoundsAndInactiveSessionsIgnoreEvents() {
        final SubtickSession session = new SubtickSession("r", BOUNDS, false);
        session.beginStep(1L, 1);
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
    void multiStepCallAdvancesStepByCount() {
        final SubtickSession session = new SubtickSession("r", BOUNDS, false);
        session.beginStep(5L, 4);
        assertEquals(4L, session.step());
    }

    private static BlockPos pos(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }
}
