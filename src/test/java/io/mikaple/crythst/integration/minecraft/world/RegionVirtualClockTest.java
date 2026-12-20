package io.mikaple.crythst.integration.minecraft.world;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.server.Bootstrap;
import io.mikaple.crythst.api.world.RegionBounds;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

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
    void dueScheduledTicksUseVanillaPriorityAndSubOrder() {
        final List<ScheduledTick<?>> due = new ArrayList<>();
        due.add(new ScheduledTick<>(Blocks.STONE, new BlockPos(0, 0, 0), 100L,
                TickPriority.NORMAL, 5L));
        due.add(new ScheduledTick<>(Blocks.DIRT, new BlockPos(1, 0, 0), 101L,
                TickPriority.EXTREMELY_HIGH, 9L));
        due.add(new ScheduledTick<>(Blocks.SAND, new BlockPos(2, 0, 0), 99L,
                TickPriority.NORMAL, 1L));
        RegionTickManager.sortDueScheduledTicks(due);
        assertEquals(List.of(Blocks.DIRT, Blocks.SAND, Blocks.STONE),
                due.stream().map(ScheduledTick::type).toList());
    }

    @Test
    void blockEntityTickersKeepGlobalOrderInsteadOfPositionHashOrder() {
        final List<TickingBlockEntity> tickers = new ArrayList<>(List.of(
                new FakeTicker(new BlockPos(5, 50, 5), false),
                new FakeTicker(new BlockPos(20, 50, 20), false),
                new FakeTicker(new BlockPos(1, 50, 1), false),
                new FakeTicker(new BlockPos(3, 50, 3), true)));
        final RegionBounds bounds = new RegionBounds(0, 0, 10, 10, 40, 60);
        final List<TickingBlockEntity> filtered = RegionTickManager
                .filterBlockEntityTickers(tickers, bounds, pos -> true);
        assertEquals(List.of(new BlockPos(5, 50, 5), new BlockPos(1, 50, 1)),
                filtered.stream().map(TickingBlockEntity::getPos).toList());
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

    private static final class FakeTicker implements TickingBlockEntity {
        private final BlockPos pos;
        private final boolean removed;

        private FakeTicker(BlockPos pos, boolean removed) {
            this.pos = pos;
            this.removed = removed;
        }

        @Override
        public void tick() {
        }

        @Override
        public boolean isRemoved() {
            return removed;
        }

        @Override
        public BlockPos getPos() {
            return pos;
        }

        @Override
        public String getType() {
            return "test";
        }
    }
}
