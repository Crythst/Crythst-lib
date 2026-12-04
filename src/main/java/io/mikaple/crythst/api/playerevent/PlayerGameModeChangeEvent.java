package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;

/**
 * Fired before a player's game mode changes.
 * Cancellation rejects the change and returns {@code false} to the caller, so
 * the player keeps the old game mode.
 */
public final class PlayerGameModeChangeEvent extends AbstractPlayerEvent {
    private final GameType from;
    private final GameType to;

    public PlayerGameModeChangeEvent(ServerPlayer player, GameType from, GameType to) {
        super(player, true);
        this.from = Validate.notNull(from, "from");
        this.to = Validate.notNull(to, "to");
    }

    public GameType from() {
        return from;
    }

    public GameType to() {
        return to;
    }
}
