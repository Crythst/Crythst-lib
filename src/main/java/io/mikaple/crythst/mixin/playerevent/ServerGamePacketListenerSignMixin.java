package io.mikaple.crythst.mixin.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerSignEditEvent;
import net.minecraft.network.protocol.game.ServerboundSignUpdatePacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.FilteredText;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Fires the sign-edit event before vanilla updates the block entity.
 * Cancellation drops the packet, so the server keeps the old sign text.
 */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerGamePacketListenerSignMixin {
    @Inject(method = "updateSignText", at = @At("HEAD"), cancellable = true)
    private void crythst$signEdit(ServerboundSignUpdatePacket packet,
                                  List<FilteredText> filteredLines,
                                  CallbackInfo callback) {
        final ServerPlayer player = ((ServerGamePacketListenerImpl) (Object) this).player;
        if (player == null) {
            return;
        }
        final @Nullable BlockEntity blockEntity = player.level().getBlockEntity(packet.pos());
        final @Nullable SignBlockEntity sign =
                blockEntity instanceof SignBlockEntity signBlockEntity ? signBlockEntity : null;
        if (!PlayerEvents.fire(new PlayerSignEditEvent(
                player, packet.pos(), packet.slot(), packet.lines(), sign))) {
            callback.cancel();
        }
    }
}
