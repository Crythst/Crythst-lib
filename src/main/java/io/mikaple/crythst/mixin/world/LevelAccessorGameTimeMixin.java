package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import net.minecraft.world.level.LevelAccessor;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Serves the controlled region tick time to vanilla block logic while a
 * controlled tick/update is executing. Outside that narrow window the normal
 * world clock is used unchanged.
 */
@Mixin(LevelAccessor.class)
public interface LevelAccessorGameTimeMixin {
    @Inject(method = "getGameTime", at = @At("HEAD"), cancellable = true)
    private void crythst$controlledGameTime(CallbackInfoReturnable<Long> callback) {
        final Long time = RegionTickHooks.controlledGameTime((LevelAccessor) this);
        if (time != null) {
            callback.setReturnValue(time);
        }
    }
}
