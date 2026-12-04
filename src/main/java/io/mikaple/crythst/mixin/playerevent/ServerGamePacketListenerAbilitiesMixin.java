package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerFlyToggleEvent;
import net.minecraft.network.protocol.game.ServerboundPlayerAbilitiesPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fires the fly-toggle event before a client ability packet is applied.
 * Cancellation rejects the packet, leaving the server-side flying flag alone.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerAbilitiesMixin {
    @Inject(
            method = "handlePlayerAbilities",
            at = @At(
                    value = "INVOKE",
                    target = "Lnet/minecraft/network/protocol/PacketUtils;"
                            + "ensureRunningOnSameThread(Lnet/minecraft/network/protocol/Packet;"
                            + "Lnet/minecraft/network/PacketListener;"
                            + "Lnet/minecraft/server/level/ServerLevel;)V",
                    shift = At.Shift.AFTER),
            cancellable = true)
    private void crythst$flyToggle(ServerboundPlayerAbilitiesPacket packet, CallbackInfo callback) {
        final ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        if (player == null || packet.isFlying() == player.getAbilities().flying) {
            return;
        }
        if (!PlayerEvents.fire(new PlayerFlyToggleEvent(player, packet.isFlying()))) {
            callback.cancel();
            // The client already flipped its local flag; resend the authoritative
            // abilities so it does not keep flying until the next unrelated update.
            player.onUpdateAbilities();
        }
    }
}
