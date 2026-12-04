package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerTeleportEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.Set;

/**
 * Fires before the direct {@code teleportTo} path. Cancellation returns
 * {@code false}, so the caller knows the teleport was rejected and the player
 * stays put.
 */
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerTeleportMixin {
    @Inject(
            method = "teleportTo(Lnet/minecraft/server/level/ServerLevel;DDDLjava/util/Set;FFZ)Z",
            at = @At("HEAD"),
            cancellable = true
    )
    private void crythst$teleport(ServerLevel targetLevel, double x, double y, double z,
                                  Set<Relative> relatives, float yRot, float xRot,
                                  boolean setCamera, CallbackInfoReturnable<Boolean> callback) {
        final ServerPlayer player = (ServerPlayer) (Object) this;
        if (!PlayerEvents.fire(new PlayerTeleportEvent(
                player, targetLevel, player.position(), new Vec3(x, y, z), relatives))) {
            callback.setReturnValue(false);
        }
    }
}
