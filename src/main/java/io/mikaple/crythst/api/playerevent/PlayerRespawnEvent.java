package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired after a player has respawned.
 *
 * <p>{@link #player()} is the new player instance; {@link #oldPlayer()} is the
 * one that died or left the end. Observational only.</p>
 */
public final class PlayerRespawnEvent extends AbstractPlayerEvent {
    private final ServerPlayer oldPlayer;
    private final boolean alive;

    public PlayerRespawnEvent(ServerPlayer player, ServerPlayer oldPlayer, boolean alive) {
        super(player, false);
        this.oldPlayer = Validate.notNull(oldPlayer, "oldPlayer");
        this.alive = alive;
    }

    /** The previous player instance. */
    public ServerPlayer oldPlayer() {
        return oldPlayer;
    }

    /** Whether the respawn was a normal death respawn. */
    public boolean alive() {
        return alive;
    }
}
