package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerShieldBlockEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Optional;

/**
 * Fires when a player's blocking item reduces damage. Cancellation restores
 * the original amount, so the shield block has no effect for this hit.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntityShieldBlockMixin {
    @Inject(
            method = "applyItemBlocking(Lnet/minecraft/server/level/ServerLevel;"
                    + "Lnet/minecraft/world/damagesource/DamageSource;F)Ljava/util/Optional;",
            at = @At("RETURN"),
            cancellable = true
    )
    private void crythst$shieldBlock(ServerLevel level, DamageSource source, float amount,
                                     CallbackInfoReturnable<Optional<Float>> callback) {
        final LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof ServerPlayer player)) {
            return;
        }
        final Optional<Float> reduction = callback.getReturnValue();
        if (reduction == null || reduction.isEmpty()) {
            return;
        }
        final float blocked = reduction.get();
        if (!PlayerEvents.fire(new PlayerShieldBlockEvent(
                player, level, source, amount, blocked))) {
            callback.setReturnValue(Optional.empty());
        }
    }
}
