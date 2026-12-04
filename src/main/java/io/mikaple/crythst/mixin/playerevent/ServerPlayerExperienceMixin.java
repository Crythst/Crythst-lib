package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerExperienceChangeEvent;
import io.mikaple.crythst.api.playerevent.PlayerLevelChangeEvent;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires before XP points or levels are applied. Cancellation prevents the
 * gain; because vanilla XP gains may internally call the level method several
 * times, listeners can observe multiple level events for one point gain.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerExperienceMixin {
    @Inject(method = "giveExperiencePoints", at = @At("HEAD"), cancellable = true)
    private void crythst$experience(int amount, CallbackInfo callback) {
        if (amount == 0) {
            return;
        }
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (!PlayerEvents.fire(new PlayerExperienceChangeEvent(
                player, amount, player.totalExperience,
                player.experienceLevel, player.experienceProgress))) {
            callback.cancel();
        }
    }

    @Inject(method = "giveExperienceLevels", at = @At("HEAD"), cancellable = true)
    private void crythst$level(int delta, CallbackInfo callback) {
        if (delta == 0) {
            return;
        }
        final ServerPlayer player = (ServerPlayer) (Object) this;
        final int oldLevel = player.experienceLevel;
        final int newLevel = Math.max(0, oldLevel + delta);
        if (!PlayerEvents.fire(new PlayerLevelChangeEvent(
                player, delta, oldLevel, newLevel))) {
            callback.cancel();
        }
    }
}
