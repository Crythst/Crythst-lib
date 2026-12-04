package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerItemUseFinishEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a completed item use before vanilla consumes the stack and applies
 * the item's finish effects. Observational only.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerCompleteUsingItemMixin {
    @Inject(method = "completeUsingItem", at = @At("HEAD"))
    private void crythst$itemUseFinish(CallbackInfo callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        final ItemStack stack = player.getUseItem();
        if (!stack.isEmpty()) {
            PlayerEvents.dispatch(new PlayerItemUseFinishEvent(player, stack));
        }
    }
}
