package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerCraftEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ResultSlot;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a crafting result take. The result has already been removed from
 * the slot, so the event is observational.
 */
@Mixin(ResultSlot.class)
public abstract class ResultSlotCraftMixin {
    @Inject(method = "onTake", at = @At("HEAD"))
    private void crythst$craft(Player player, ItemStack stack, CallbackInfo callback) {
        if (player instanceof ServerPlayer serverPlayer) {
            PlayerEvents.dispatch(new PlayerCraftEvent(serverPlayer, stack));
        }
    }
}
