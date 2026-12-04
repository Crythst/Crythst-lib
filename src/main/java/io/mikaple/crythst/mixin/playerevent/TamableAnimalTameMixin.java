package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerTameEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a successful player tame. Observational only.
 */
@Mixin(TamableAnimal.class)
public abstract class TamableAnimalTameMixin {
    @Inject(method = "tame", at = @At("HEAD"))
    private void crythst$tame(Player player, CallbackInfo callback) {
        if (player instanceof ServerPlayer serverPlayer) {
            PlayerEvents.dispatch(new PlayerTameEvent(
                    serverPlayer, (TamableAnimal) (Object) this));
        }
    }
}
