package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerFallDamageEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Fires before fall damage is applied. Cancellation returns {@code false},
 * which suppresses fall damage and its side effects for this landing.
 */
@Mixin(Player.class)
public abstract class PlayerFallDamageMixin {
    @Inject(
            method = "causeFallDamage(DFLnet/minecraft/world/damagesource/DamageSource;)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$fallDamage(double fallDistance, float damageMultiplier,
                                    DamageSource source, CallbackInfoReturnable<Boolean> callback) {
        final Player self = (Player) (Object) this;
        if (!(self instanceof ServerPlayer player)) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerFallDamageEvent(
                player, fallDistance, damageMultiplier, source))) {
            callback.setReturnValue(false);
        }
    }
}
