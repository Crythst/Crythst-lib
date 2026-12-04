package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;

import java.util.UUID;

/**
 * Base contract for every server-side player behaviour event.
 *
 * <p>Events are created and dispatched on the server thread. They are short
 * lived: do not retain an event instance after the callback returns. Concrete
 * events expose their action-specific data in addition to the common player,
 * level and game-time accessors.</p>
 *
 * <p>{@link #cancelable()} tells whether a listener may call
 * {@link #setCancelled(boolean)}. Cancelable events document what cancellation
 * actually prevents; observational events are dispatched for information only
 * and reject cancellation.</p>
 */
public interface PlayerBehaviorEvent {

    /** Player performing (or being the subject of) the behaviour. */
    ServerPlayer player();

    /** Server level the event belongs to. */
    ServerLevel level();

    /** Level game time at the moment the event was created. */
    long gameTime();

    /** Whether this event supports cancellation. */
    boolean cancelable();

    /** Whether a listener cancelled this event. Always {@code false} for observational events. */
    boolean cancelled();

    /**
     * Sets the cancelled state.
     *
     * @throws UnsupportedOperationException when the event is observational
     */
    void setCancelled(boolean cancelled);

    /** Convenience alias for {@link #setCancelled(boolean)} with {@code true}. */
    default void cancel() {
        setCancelled(true);
    }

    /** Stable UUID of the player. */
    default UUID playerId() {
        return player().getUUID();
    }

    /** Game-profile name of the player, independent of custom display names. */
    default String playerName() {
        return player().getGameProfile().name();
    }
}
