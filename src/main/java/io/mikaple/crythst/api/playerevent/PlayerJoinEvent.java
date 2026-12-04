package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired after a player has fully joined the server.
 * Observational only.
 */
public final class PlayerJoinEvent extends AbstractPlayerEvent {
    public PlayerJoinEvent(ServerPlayer player) {
        super(player, false);
    }
}
