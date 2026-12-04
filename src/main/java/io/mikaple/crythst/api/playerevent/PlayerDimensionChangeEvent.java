package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired after a player has changed dimension.
 *
 * <p>The event uses the destination level as {@link #level()} and carries both
 * sides of the transition. Observational only; Fabric's level-change callback
 * runs after the move has completed.</p>
 */
public final class PlayerDimensionChangeEvent extends AbstractPlayerEvent {
    private final ServerLevel from;
    private final ServerLevel to;

    public PlayerDimensionChangeEvent(ServerPlayer player, ServerLevel from, ServerLevel to) {
        super(player, to, false);
        this.from = Validate.notNull(from, "from");
        this.to = Validate.notNull(to, "to");
    }

    /** Level the player came from. */
    public ServerLevel from() {
        return from;
    }

    /** Level the player arrived in. */
    public ServerLevel to() {
        return to;
    }
}
