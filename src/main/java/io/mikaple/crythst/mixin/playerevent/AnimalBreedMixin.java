package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerBreedEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a player feeding an animal into love mode (breeding start).
 * Observational only.
 */
@Mixin(Animal.class)
public abstract class AnimalBreedMixin {
    @Inject(method = "setInLove", at = @At("HEAD"))
    private void crythst$breed(Player player, CallbackInfo callback) {
        if (player instanceof ServerPlayer serverPlayer) {
            PlayerEvents.dispatch(new PlayerBreedEvent(
                    serverPlayer, (Animal) (Object) this));
        }
    }
}
