package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerItemPickupEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports an item pickup. Fired at the head so the item entity still exposes
 * its stack; the pickup itself has already been decided by vanilla.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerItemPickupMixin {
    @Inject(method = "onItemPickup", at = @At("HEAD"))
    private void crythst$itemPickup(ItemEntity itemEntity, CallbackInfo callback) {
        PlayerEvents.dispatch(new PlayerItemPickupEvent(
                (ServerPlayer) (Object) this, itemEntity, itemEntity.getItem()));
    }
}
