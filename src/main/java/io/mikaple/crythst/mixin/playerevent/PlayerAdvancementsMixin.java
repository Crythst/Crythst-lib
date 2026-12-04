package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerAdvancementEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.PlayerAdvancements;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Reports a newly awarded advancement. The mixin runs at {@code RETURN} and
 * only dispatches when vanilla actually awarded progress. Observational only.
 */
@Mixin(PlayerAdvancements.class)
public abstract class PlayerAdvancementsMixin {
    @Shadow
    private ServerPlayer player;

    @Inject(method = "award", at = @At("RETURN"))
    private void crythst$advancement(AdvancementHolder advancement, String criterion,
                                     CallbackInfoReturnable<Boolean> callback) {
        if (callback.getReturnValue() && player != null) {
            PlayerEvents.dispatch(new PlayerAdvancementEvent(player, advancement, criterion));
        }
    }
}
