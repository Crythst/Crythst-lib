package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import io.mikaple.crythst.api.world.RegionBounds;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BlockUpdateTimelineTest {
    private static final RegionBounds BOUNDS = new RegionBounds(0, 0, 16, 16, 0, 16);

    @Test
    void groupsByTickAndPreservesVanillaOrder() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS);
        timeline.beginTick(100L);
        assertTrue(timeline.record(BlockUpdateKind.NEIGHBOR, pos(1, 2, 3), null, "a"));
        assertTrue(timeline.record(BlockUpdateKind.SHAPE, pos(4, 5, 6), pos(1, 2, 3), "b"));
        assertFalse(timeline.record(BlockUpdateKind.NEIGHBOR, pos(99, 2, 3), null, "outside"));
        timeline.endTick();

        timeline.beginTick(101L);
        assertTrue(timeline.record(BlockUpdateKind.SCHEDULED_BLOCK, pos(7, 8, 9), null, "c"));
        timeline.endTick();

        assertEquals(2, timeline.eventCount(100L));
        assertEquals(0, timeline.event(100L, 0).sequence());
        assertEquals(1, timeline.event(100L, 1).sequence());
        assertEquals(BlockUpdateKind.SHAPE, timeline.event(100L, 1).kind());
        assertEquals(pos(1, 2, 3), timeline.event(100L, 1).source());
        assertEquals(1, timeline.eventCount(101L));
        assertEquals(Long.valueOf(100L), timeline.firstTick());
        assertEquals(Long.valueOf(101L), timeline.lastTick());
        assertEquals(Long.valueOf(101L), timeline.nextTick(100L));
        assertEquals(2, timeline.tickCount());
        assertEquals(3, timeline.totalEvents());
    }

    @Test
    void emptyTicksAreNotStored() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS);
        timeline.beginTick(1L);
        timeline.endTick();
        assertNull(timeline.firstTick());
        assertEquals(0, timeline.tickCount());
        assertNull(timeline.nextTick(1L));
    }

    @Test
    void perTickCapTruncatesAndFlagsTheTick() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS, 2, 4);
        timeline.beginTick(10L);
        assertTrue(timeline.record(BlockUpdateKind.NEIGHBOR, pos(1, 1, 1), null, "a"));
        assertTrue(timeline.record(BlockUpdateKind.NEIGHBOR, pos(2, 2, 2), null, "b"));
        assertFalse(timeline.record(BlockUpdateKind.NEIGHBOR, pos(3, 3, 3), null, "c"));
        timeline.endTick();
        assertEquals(2, timeline.eventCount(10L));
        assertTrue(timeline.wasTruncated(10L));
        assertEquals(1, timeline.truncatedTickCount());
    }

    @Test
    void oldTicksAreEvicted() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS, 16, 2);
        for (long tick = 1L; tick <= 3L; tick++) {
            timeline.beginTick(tick);
            timeline.record(BlockUpdateKind.NEIGHBOR, pos(1, 1, 1), null, "x");
            timeline.endTick();
        }
        assertEquals(2, timeline.tickCount());
        assertEquals(Long.valueOf(2L), timeline.firstTick());
        assertEquals(Long.valueOf(3L), timeline.lastTick());
        assertNull(timeline.event(1L, 0));
    }

    @Test
    void openTickIsReadableBeforeItEnds() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS);
        timeline.beginTick(50L);
        timeline.record(BlockUpdateKind.NEIGHBOR, pos(1, 1, 1), null, "a");
        assertEquals(Long.valueOf(50L), timeline.openTick());
        assertEquals(1, timeline.eventCount(50L));
        assertEquals(1, timeline.totalEvents());
        timeline.endTick();
        assertNull(timeline.openTick());
    }

    @Test
    void sameGameTimeStaysOneContinuousTick() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS);
        timeline.beginTick(70L);
        timeline.record(BlockUpdateKind.NEIGHBOR, pos(1, 1, 1), null, "a");
        // START_LEVEL_TICK for the same game time must not finalise the
        // pre-tick list.
        timeline.beginTick(70L);
        timeline.record(BlockUpdateKind.NEIGHBOR, pos(2, 2, 2), null, "b");
        timeline.endTick();
        assertEquals(2, timeline.eventCount(70L));
        assertEquals(0, timeline.event(70L, 0).sequence());
        assertEquals(1, timeline.event(70L, 1).sequence());
    }

    @Test
    void updatesAfterEndAreMergedBackIntoTheSameTick() {
        final BlockUpdateTimeline timeline = new BlockUpdateTimeline(BOUNDS);
        timeline.beginTick(80L);
        timeline.record(BlockUpdateKind.NEIGHBOR, pos(1, 1, 1), null, "a");
        timeline.endTick();
        // A command or player action can update blocks between ticks; it must
        // join the same game time rather than overwrite or disappear.
        timeline.beginTick(80L);
        timeline.record(BlockUpdateKind.NEIGHBOR, pos(2, 2, 2), null, "b");
        timeline.endTick();
        assertEquals(2, timeline.eventCount(80L));
        assertEquals(0, timeline.event(80L, 0).sequence());
        assertEquals(1, timeline.event(80L, 1).sequence());
    }

    private static BlockPos pos(int x, int y, int z) {
        return new BlockPos(x, y, z);
    }
}
