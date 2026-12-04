package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEnchantEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a paid enchantment after vanilla has decided to apply it.
 * Observational only.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerEnchantMixin {
    @Inject(method = "onEnchantmentPerformed", at = @At("HEAD"))
    private void crythst$enchant(ItemStack stack, int cost, CallbackInfo callback) {
        PlayerEvents.dispatch(new PlayerEnchantEvent((ServerPlayer) (Object) this, stack, cost));
    }
}
