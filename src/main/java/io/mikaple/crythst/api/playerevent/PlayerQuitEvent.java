package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a player leaves the server.
 * Observational only; the player object is still readable during the callback.
 */
public final class PlayerQuitEvent extends AbstractPlayerEvent {
    public PlayerQuitEvent(ServerPlayer player) {
        super(player, false);
    }
}
