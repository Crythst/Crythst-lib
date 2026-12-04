package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerDismountEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires before a player is removed from a vehicle. Cancellation keeps the
 * player riding. Because vanilla also calls this during death and teleport
 * cleanup, listeners should only block an ordinary dismount.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerDismountMixin {
    @Inject(method = "removeVehicle", at = @At("HEAD"), cancellable = true)
    private void crythst$dismount(CallbackInfo callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        final Entity vehicle = player.getVehicle();
        if (vehicle == null) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerDismountEvent(player, vehicle))) {
            callback.cancel();
        }
    }
}
