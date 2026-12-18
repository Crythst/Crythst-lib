package io.mikaple.crythst.mixin.world;

import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Immediate-tick access for {@code RegionTickManager}.
 *
 * <p>Vanilla's per-level tick loop drains these queues globally. A controlled
 * region step executes only the due work inside its own bounds, so it needs
 * the private singles-tick dispatch methods and the block-event queue without
 * ticking the whole level.</p>
 */
@Mixin(ServerLevel.class)
public interface ServerLevelTickInvoker {
    @Invoker("tickBlock")
    void crythst$tickBlock(BlockPos pos, Block block);

    @Invoker("tickFluid")
    void crythst$tickFluid(BlockPos pos, Fluid fluid);

    @Invoker("doBlockEvent")
    boolean crythst$doBlockEvent(BlockEventData event);

    @Accessor("blockEvents")
    ObjectLinkedOpenHashSet<BlockEventData> crythst$blockEvents();
}
