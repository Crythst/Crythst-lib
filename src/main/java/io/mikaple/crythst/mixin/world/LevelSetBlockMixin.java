package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Observes successful direct block-state changes through {@code Level#setBlock}.
 *
 * <p>The injection runs at RETURN so failed placements (invalid bounds, debug
 * levels, no state change) are not recorded. Only server levels are passed to
 * the recorder; client-side level mutation stays untouched.</p>
 */
@Mixin(Level.class)
public abstract class LevelSetBlockMixin {
    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void crythst$recordSetBlock(BlockPos pos, BlockState state, int flags,
                                        int recursionLeft,
                                        CallbackInfoReturnable<Boolean> callback) {
        if (!Boolean.TRUE.equals(callback.getReturnValue())) {
            return;
        }
        if ((Object) this instanceof ServerLevel level) {
            BlockUpdateRecorder.recordSetBlock(level, pos, state, flags);
        }
    }
}
