package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerItemDropEvent;
import io.mikaple.crythst.integration.minecraft.playerevent.PlayerDropTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Prediction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports item drops before the stack leaves the inventory.
 *
 * <p>{@code drop(boolean)} removes the selected stack before delegating, so
 * that method is the cancellation point. The inner
 * {@code drop(ItemStack, ...)} event is suppressed for the same synchronous
 * call to avoid a duplicate and to avoid cancelling after the removal.</p>
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerItemDropMixin {
    @Inject(method = "drop(Z)V", at = @At("HEAD"), cancellable = true)
    private void crythst$dropSelected(boolean all, CallbackInfo callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        final ItemStack selected = player.getInventory().getSelectedItem();
        if (selected.isEmpty()) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerItemDropEvent(player, selected, true))) {
            callback.cancel();
            return;
        }
        PlayerDropTracker.begin(player);
    }

    @Inject(method = "drop(Z)V", at = @At("RETURN"))
    private void crythst$dropSelectedEnd(boolean all, CallbackInfo callback) {
        PlayerDropTracker.end((ServerPlayer) (Object) this);
    }

    @Inject(
            method = "drop(Lnet/minecraft/world/item/ItemStack;Z"
                    + "Lnet/minecraft/util/Prediction;)"
                    + "Lnet/minecraft/world/entity/item/ItemEntity;",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$dropStack(ItemStack stack, boolean dropAround, Prediction prediction,
                                   CallbackInfoReturnable<ItemEntity> callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (stack.isEmpty() || PlayerDropTracker.consume(player)) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerItemDropEvent(player, stack, dropAround))) {
            callback.setReturnValue(null);
        }
    }
}
