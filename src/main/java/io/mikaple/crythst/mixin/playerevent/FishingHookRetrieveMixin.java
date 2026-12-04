package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerFishEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.FishingHook;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports a player reeling in a fishing hook. Observational only.
 */
@Mixin(FishingHook.class)
public abstract class FishingHookRetrieveMixin {
    @Inject(method = "retrieve", at = @At("HEAD"))
    private void crythst$fish(ItemStack stack, CallbackInfoReturnable<Integer> callback) {
        final Player owner = ((FishingHook) (Object) this).getPlayerOwner();
        if (owner instanceof ServerPlayer player) {
            PlayerEvents.dispatch(new PlayerFishEvent(player, (FishingHook) (Object) this, stack));
        }
    }
}
