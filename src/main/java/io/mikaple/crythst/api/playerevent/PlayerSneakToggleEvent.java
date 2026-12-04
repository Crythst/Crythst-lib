package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a player's shift/sneak flag is about to change.
 * Cancellation leaves the flag unchanged.
 */
public final class PlayerSneakToggleEvent extends AbstractPlayerEvent {
    private final boolean sneaking;

    public PlayerSneakToggleEvent(ServerPlayer player, boolean sneaking) {
        super(player, true);
        this.sneaking = sneaking;
    }

    public boolean sneaking() {
        return sneaking;
    }
}
