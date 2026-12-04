package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a player's sprinting flag is about to change.
 * Cancellation leaves the flag unchanged.
 */
public final class PlayerSprintToggleEvent extends AbstractPlayerEvent {
    private final boolean sprinting;

    public PlayerSprintToggleEvent(ServerPlayer player, boolean sprinting) {
        super(player, true);
        this.sprinting = sprinting;
    }

    public boolean sprinting() {
        return sprinting;
    }
}
