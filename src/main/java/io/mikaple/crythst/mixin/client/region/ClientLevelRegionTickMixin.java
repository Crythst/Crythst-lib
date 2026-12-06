package io.mikaple.crythst.mixin.client.region;

import io.mikaple.crythst.client.region.ClientRegionTickCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Client mirror of the server's frozen-region entity guard.
 *
 * <p>Players and display entities are never frozen. Non-player entities are
 * skipped while any enabled frozen region contains their position.</p>
 */
@Mixin(ClientLevel.class)
public abstract class ClientLevelRegionTickMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void crythst$skipFrozenEntity(Entity entity, CallbackInfo callback) {
        if (entity instanceof Player || entity instanceof Display) {
            return;
        }
        final ClientLevel level = (ClientLevel) (Object) this;
        if (!ClientRegionTickCache.INSTANCE.shouldTickAt(level,
                entity.getX(), entity.getY(), entity.getZ(), level.getGameTime())) {
            callback.cancel();
        }
    }

    @Inject(method = "tickPassenger", at = @At("HEAD"), cancellable = true)
    private void crythst$skipFrozenPassenger(Entity vehicle, Entity entity,
                                             CallbackInfo callback) {
        if (entity instanceof Player || entity instanceof Display) {
            return;
        }
        final ClientLevel level = (ClientLevel) (Object) this;
        if (!ClientRegionTickCache.INSTANCE.shouldTickAt(level,
                entity.getX(), entity.getY(), entity.getZ(), level.getGameTime())) {
            callback.cancel();
        }
    }
}
