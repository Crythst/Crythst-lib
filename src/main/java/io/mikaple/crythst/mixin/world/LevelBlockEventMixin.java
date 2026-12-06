package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes block event dispatch (piston retractions, note blocks, chests, ...).
 *
 * <p>This is the vanilla entry point that forwards to
 * {@code BlockState#triggerEvent}; recording at HEAD keeps the event in the
 * same order the level processed it.</p>
 */
@Mixin(Level.class)
public abstract class LevelBlockEventMixin {
    @Inject(method = "blockEvent", at = @At("HEAD"))
    private void crythst$recordBlockEvent(BlockPos pos, Block block, int id, int param,
                                          CallbackInfo callback) {
        if ((Object) this instanceof ServerLevel level) {
            BlockUpdateRecorder.recordBlockEvent(level, pos, block, id, param);
        }
    }
}
