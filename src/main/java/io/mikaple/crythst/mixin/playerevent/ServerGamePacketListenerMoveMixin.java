package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerPostMoveEvent;
import io.mikaple.crythst.api.playerevent.PlayerPreMoveEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import net.minecraft.network.protocol.game.ServerboundMovePlayerPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Reports the server-side movement packet before and after vanilla applies it.
 *
 * <p>Pre-event cancellation drops the packet, which is the same path vanilla
 * uses for rejected movement. The client is corrected by the next
 * authoritative position update. The post event exposes the previous-tick
 * position as {@code from}, because the exact accepted packet position has
 * already been merged into the player at {@code RETURN}.</p>
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerMoveMixin {
    @Inject(
            method = "handleMovePlayer",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;"
                            + "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;"
                            + "Lnet/minecraft/network/PacketListener;"
                            + "Lnet/minecraft/server/level/ServerLevel;)V",
                    shift = At.Shift.AFTER),
            cancellable = true)
    private void crythst$preMove(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        final ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        if (player == null) {
            return;
        }
        final Vec3 from = player.position();
        final Vec3 to = new Vec3(
                packet.getX(from.x), packet.getY(from.y), packet.getZ(from.z));
        if (!PlayerEvents.fire(new PlayerPreMoveEvent(
                player, from, to, packet.getYRot(player.getYRot()), packet.getXRot(player.getXRot())))) {
            callback.cancel();
        }
    }

    @Inject(method = "handleMovePlayer", at = @At("RETURN"))
    private void crythst$postMove(ServerboundMovePlayerPacket packet, CallbackInfo callback) {
        final ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        if (player == null) {
            return;
        }
        PlayerEvents.dispatch(new PlayerPostMoveEvent(
                player,
                new Vec3(player.xo, player.yo, player.zo),
                player.position(),
                player.getYRot(),
                player.getXRot()));
    }
}
