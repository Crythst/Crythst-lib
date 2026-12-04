package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

/**
 * Shared implementation for player behaviour events.
 *
 * <p>Subclasses add immutable action data. A subclass chooses whether the
 * event is cancelable once, at construction time; listeners cannot turn an
 * observational event into a cancelable one.</p>
 */
public abstract class AbstractPlayerEvent implements PlayerBehaviorEvent {
    private final ServerPlayer player;
    private final ServerLevel level;
    private final long gameTime;
    private final boolean cancelable;
    private boolean cancelled;

    /**
     * Creates an event bound to the player's current level.
     */
    protected AbstractPlayerEvent(ServerPlayer player, boolean cancelable) {
        this(player, player.level(), cancelable);
    }

    /**
     * Creates an event bound to an explicit level.
     *
     * <p>Use this overload when the event describes a transition and the
     * relevant level differs from the player's current level.</p>
     */
    protected AbstractPlayerEvent(ServerPlayer player, ServerLevel level, boolean cancelable) {
        this.player = Validate.notNull(player, "player");
        this.level = Validate.notNull(level, "level");
        this.gameTime = level.getGameTime();
        this.cancelable = cancelable;
    }

    @Override
    public final ServerPlayer player() {
        return player;
    }

    @Override
    public final ServerLevel level() {
        return level;
    }

    @Override
    public final long gameTime() {
        return gameTime;
    }

    @Override
    public final boolean cancelable() {
        return cancelable;
    }

    @Override
    public final boolean cancelled() {
        return cancelled;
    }

    @Override
    public final void setCancelled(boolean cancelled) {
        if (!cancelable) {
            throw new UnsupportedOperationException(
                    getClass().getSimpleName() + " is observational and cannot be cancelled");
        }
        this.cancelled = cancelled;
    }
}
