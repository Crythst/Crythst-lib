package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops non-player entity ticking inside frozen regions. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTickNonPassengerMixin {
    @Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
    private void crythst$skipFrozenEntity(Entity entity, CallbackInfo callback) {
        if (entity instanceof Player) {
            return;
        }
        final ServerLevel level = (ServerLevel) (Object) this;
        if (RegionTickHooks.isFrozen(level, entity.blockPosition())) {
            callback.cancel();
        }
    }
}
