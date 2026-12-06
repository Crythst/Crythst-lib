package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.mixin.LevelTicksAccessor;
import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads.ScheduledTickView;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Read-only scanner for pending scheduled block and fluid ticks in a region.
 *
 * <p>Vanilla keeps each tick queue in per-chunk containers. The scanner peeks
 * at those containers without polling them, so the observed queue and the
 * vanilla execution order are unchanged. Only ticks strictly in the future are
 * returned; the currently-draining tick belongs to the timeline instead.</p>
 */
public final class ScheduledTickScanner {
    /** Stable ordering used for both the wire view and tests. */
    public static final Comparator<ScheduledTickView> ORDER =
            Comparator.comparingLong(ScheduledTickView::triggerIn)
                    .thenComparingInt(ScheduledTickView::priority)
                    .thenComparingLong(ScheduledTickView::subOrder);

    private ScheduledTickScanner() {
    }

    /**
     * Returns pending ticks inside {@code bounds}, sorted and capped.
     *
     * @param now current level game time
     * @param max maximum number of views to return; non-positive yields none
     */
    public static List<ScheduledTickView> scan(ServerLevel level, RegionBounds bounds,
                                               long now, int max) {
        if (level == null || bounds == null || max <= 0) {
            return List.of();
        }
        final List<ScheduledTickView> found = new ArrayList<>();
        collect(level.getBlockTicks(), bounds, now, false, found);
        collect(level.getFluidTicks(), bounds, now, true, found);
        found.sort(ORDER);
        if (found.size() > max) {
            return List.copyOf(found.subList(0, max));
        }
        return List.copyOf(found);
    }

    private static void collect(LevelTicks<?> ticks, RegionBounds bounds, long now,
                                boolean fluid, List<ScheduledTickView> out) {
        final var containers = ((LevelTicksAccessor) (Object) ticks).crythst$allContainers();
        for (LevelChunkTicks<?> container : containers.values()) {
            container.getAll().forEach(tick -> {
                if (tick.triggerTick() <= now || !bounds.contains(tick.pos())) {
                    return;
                }
                out.add(new ScheduledTickView(
                        tick.pos(),
                        tick.triggerTick() - now,
                        tick.priority().getValue(),
                        tick.subTickOrder(),
                        fluid || tick.type() instanceof Fluid,
                        typeId(tick)));
            });
        }
    }

    private static String typeId(ScheduledTick<?> tick) {
        if (tick.type() instanceof Block block) {
            return BuiltInRegistries.BLOCK.getKey(block).toString();
        }
        if (tick.type() instanceof Fluid fluid) {
            return BuiltInRegistries.FLUID.getKey(fluid).toString();
        }
        return String.valueOf(tick.type());
    }
}
