package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Marks the server-thread block-entity tick loop so per-ticker callbacks can
 * attribute their position to the right level. The ticker wrapper itself has no
 * level reference.
 */
@Mixin(Level.class)
public abstract class LevelTickBlockEntitiesMixin {
    @Inject(method = "tickBlockEntities", at = @At("HEAD"))
    private void crythst$beginBlockEntityTicks(CallbackInfo callback) {
        if ((Object) this instanceof ServerLevel level) {
            BlockUpdateRecorder.enterBlockEntityTicks(level);
        }
    }

    @Inject(method = "tickBlockEntities", at = @At("RETURN"))
    private void crythst$endBlockEntityTicks(CallbackInfo callback) {
        if ((Object) this instanceof ServerLevel) {
            BlockUpdateRecorder.exitBlockEntityTicks();
        }
    }
}
