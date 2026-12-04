package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerFarmlandTrampleEvent;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires before farmland turns into dirt because a player landed on it.
 * Cancellation keeps the farmland intact without suppressing fall damage.
 */
@Mixin(FarmlandBlock.class)
public abstract class FarmlandBlockTrampleMixin {
    @Inject(
            method = "turnToBaseBlock(Lnet/minecraft/world/entity/Entity;"
                    + "Lnet/minecraft/world/level/block/state/BlockState;"
                    + "Lnet/minecraft/world/level/Level;"
                    + "Lnet/minecraft/core/BlockPos;)V",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$farmlandTrample(Entity entity, BlockState state, Level level,
                                         BlockPos pos, CallbackInfo callback) {
        if (entity instanceof ServerPlayer player
                && !PlayerEvents.fire(new PlayerFarmlandTrampleEvent(player, pos))) {
            callback.cancel();
        }
    }
}
