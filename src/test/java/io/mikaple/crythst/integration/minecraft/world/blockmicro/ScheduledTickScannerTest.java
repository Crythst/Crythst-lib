package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads.ScheduledTickView;
import net.minecraft.core.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ScheduledTickScannerTest {
    @Test
    void pendingTicksSortByTriggerPriorityAndSubOrder() {
        final List<ScheduledTickView> ticks = new ArrayList<>(List.of(
                view(10L, 1, 5L),
                view(5L, 1, 5L),
                view(5L, 0, 9L),
                view(5L, 0, 2L),
                view(10L, 0, 1L)));

        ticks.sort(ScheduledTickScanner.ORDER);

        assertEquals(List.of(
                tick(5L, 0, 2L),
                tick(5L, 0, 9L),
                tick(5L, 1, 5L),
                tick(10L, 0, 1L),
                tick(10L, 1, 5L)), ticks);
    }

    private static ScheduledTickView view(long triggerIn, int priority, long subOrder) {
        return new ScheduledTickView(new BlockPos((int) triggerIn, priority, (int) subOrder),
                triggerIn, priority, subOrder, false, "minecraft:stone");
    }

    private static ScheduledTickView tick(long triggerIn, int priority, long subOrder) {
        return view(triggerIn, priority, subOrder);
    }
}
