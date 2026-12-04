package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerSprintToggleEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires when the sprinting flag is about to change. Cancellation keeps the
 * previous flag, including sprint packets from the client.
 */
@Mixin(LivingEntity.class)
public abstract class LivingEntitySprintMixin {
    @Inject(method = "setSprinting", at = @At("HEAD"), cancellable = true)
    private void crythst$sprintToggle(boolean sprinting, CallbackInfo callback) {
        final LivingEntity self = (LivingEntity) (Object) this;
        if (!(self instanceof ServerPlayer player) || player.isSprinting() == sprinting) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerSprintToggleEvent(player, sprinting))) {
            callback.cancel();
        }
    }
}
