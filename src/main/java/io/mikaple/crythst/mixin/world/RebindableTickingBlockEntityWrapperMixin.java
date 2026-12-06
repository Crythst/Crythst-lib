package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes each concrete block-entity ticker. The target is vanilla's
 * per-position rebindable wrapper, which is what {@code LevelChunk} registers
 * in the level-wide ticker list.
 */
@Mixin(targets = "net.minecraft.world.level.chunk.LevelChunk$RebindableTickingBlockEntityWrapper")
public abstract class RebindableTickingBlockEntityWrapperMixin {
    @Inject(method = "tick", at = @At("HEAD"))
    private void crythst$recordBlockEntityTick(CallbackInfo callback) {
        if ((Object) this instanceof TickingBlockEntity ticker) {
            BlockUpdateRecorder.recordBlockEntityTick(ticker.getPos(), ticker.getType());
        }
    }
}
