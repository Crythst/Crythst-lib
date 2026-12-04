package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Prevents block-entity tickers from running inside frozen regions. */
@Mixin(Level.class)
public abstract class LevelShouldTickBlocksAtMixin {
    @Inject(method = "shouldTickBlocksAt(Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void crythst$skipFrozenBlockEntity(BlockPos pos,
                                               CallbackInfoReturnable<Boolean> callback) {
        final Object self = (Object) this;
        if (self instanceof ServerLevel level && RegionTickHooks.isFrozen(level, pos)) {
            callback.setReturnValue(false);
        }
    }
}
