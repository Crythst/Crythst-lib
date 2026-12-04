package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerSneakToggleEvent;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires when the shift/sneak flag is about to change. Cancellation keeps the
 * previous flag.
 */
@Mixin(Entity.class)
public abstract class EntitySneakMixin {
    @Inject(method = "setShiftKeyDown", at = @At("HEAD"), cancellable = true)
    private void crythst$sneakToggle(boolean sneaking, CallbackInfo callback) {
        final Entity self = (Entity) (Object) this;
        if (!(self instanceof ServerPlayer player) || player.isShiftKeyDown() == sneaking) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerSneakToggleEvent(player, sneaking))) {
            callback.cancel();
        }
    }
}
