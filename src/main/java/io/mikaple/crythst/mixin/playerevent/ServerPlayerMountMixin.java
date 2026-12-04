package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerMountEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fires before a player mounts an entity. Cancellation returns {@code false}
 * to vanilla, so the player never becomes a passenger.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerMountMixin {
    @Inject(method = "startRiding(Lnet/minecraft/world/entity/Entity;ZZ)Z",
            at = @At("HEAD"), cancellable = true)
    private void crythst$mount(Entity vehicle, boolean force, boolean pack,
                               CallbackInfoReturnable<Boolean> callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (!PlayerEvents.fire(new PlayerMountEvent(player, vehicle, force))) {
            callback.setReturnValue(false);
        }
    }
}
