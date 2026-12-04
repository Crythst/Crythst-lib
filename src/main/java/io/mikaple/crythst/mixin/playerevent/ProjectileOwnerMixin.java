package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerProjectileLaunchEvent;
import io.mikaple.crythst.integration.minecraft.playerevent.PlayerProjectileTracker;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.projectile.Projectile;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports a projectile once it is owned by a player. Deduplication keeps the
 * event to one per projectile even if ownership is assigned repeatedly.
 */
@Mixin(Projectile.class)
public abstract class ProjectileOwnerMixin {
    @Inject(method = "setOwner(Lnet/minecraft/world/entity/Entity;)V", at = @At("TAIL"))
    private void crythst$projectileOwner(Entity owner, CallbackInfo callback) {
        if (!(owner instanceof ServerPlayer player)) {
            return;
        }
        final Projectile projectile = (Projectile) (Object) this;
        if (PlayerProjectileTracker.markLaunched(projectile)) {
            PlayerEvents.dispatch(new PlayerProjectileLaunchEvent(player, projectile));
        }
    }
}
