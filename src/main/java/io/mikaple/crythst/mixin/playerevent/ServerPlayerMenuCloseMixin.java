package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerBlockEntityCloseEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.integration.minecraft.playerevent.PlayerMenuTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports closing of a block-entity menu tracked by the open hook.
 * Observational only.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMenuCloseMixin {
    @Inject(method = "doCloseContainer", at = @At("HEAD"))
    private void crythst$menuClose(CallbackInfo callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        final @Nullable BlockEntity blockEntity = PlayerMenuTracker.close(player);
        if (blockEntity != null) {
            PlayerEvents.dispatch(new PlayerBlockEntityCloseEvent(player, blockEntity));
        }
    }
}
