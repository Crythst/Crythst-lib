package io.mikaple.crythst.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/**
 * Invokes the private {@code BlockDisplay#setBlockState} used by the vanilla
 * client/server. The glass marker manager needs to choose the stained-glass
 * color at runtime.
 */
@Mixin(Display.BlockDisplay.class)
public interface BlockDisplayInvoker {
    @Invoker("setBlockState")
    void crythst$setBlockState(BlockState state);
}
