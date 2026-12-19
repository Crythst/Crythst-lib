package io.mikaple.crythst.integration.minecraft.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RegionVirtualClockTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void controlledTicksAdvanceIndependentlyOfRealTime() {
        final RegionVirtualClock clock = new RegionVirtualClock();
        assertEquals(100L, clock.next(100L));
        assertEquals(101L, clock.next(105L));
        assertEquals(102L, clock.next(200L));
        final RegionVirtualClock reanchored = new RegionVirtualClock();
        assertEquals(300L, reanchored.next(300L));
    }

    @Test
    void scheduledTickRemovalMatchesRescheduledCopy() {
        final LevelChunkTicks<Block> container = new LevelChunkTicks<>();
        final BlockPos stonePos = new BlockPos(1, 2, 3);
        final BlockPos dirtPos = new BlockPos(4, 5, 6);
        container.schedule(new ScheduledTick<>(Blocks.STONE, stonePos, 10L,
                TickPriority.HIGH, 1L));
        container.schedule(new ScheduledTick<>(Blocks.DIRT, dirtPos, 10L,
                TickPriority.NORMAL, 2L));
        final ScheduledTick<Block> rescheduledCopy = new ScheduledTick<>(
                Blocks.STONE, stonePos, 10L, TickPriority.HIGH, 1L);
        RegionTickManager.removeScheduled(container, rescheduledCopy);
        assertEquals(1, container.count());
        assertEquals(Blocks.DIRT, container.peek().type());
    }
}
