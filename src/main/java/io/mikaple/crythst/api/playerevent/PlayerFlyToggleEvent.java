package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a client asks the server to change its flying flag.
 * Cancellation rejects the ability packet; the client is resynchronised by
 * vanilla's normal ability update.
 */
public final class PlayerFlyToggleEvent extends AbstractPlayerEvent {
    private final boolean flying;

    public PlayerFlyToggleEvent(ServerPlayer player, boolean flying) {
        super(player, true);
        this.flying = flying;
    }

    public boolean flying() {
        return flying;
    }
}
