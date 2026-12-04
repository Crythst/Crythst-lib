package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerTradeEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.MerchantResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a completed villager trade. Observational only.
 */
@Mixin(MerchantResultSlot.class)
public abstract class MerchantResultSlotTradeMixin {
    @Inject(method = "onTake", at = @At("HEAD"))
    private void crythst$trade(Player player, ItemStack stack, CallbackInfo callback) {
        if (player instanceof ServerPlayer serverPlayer) {
            PlayerEvents.dispatch(new PlayerTradeEvent(serverPlayer, stack));
        }
    }
}
