package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import net.minecraft.server.level.ServerPlayer;

import java.util.Objects;
import java.util.function.Consumer;

/**
 * Static facade for the server-side player behaviour bus.
 *
 * <p>Mods normally register through this class:
 * <pre>{@code
 * PlayerEvents.register(PlayerBlockBreakEvent.class, event -> {
 *     if (event.player().isCreative()) {
 *         event.cancel();
 *     }
 * });
 * }</pre>
 * The returned handle removes the listener when closed. Events are dispatched
 * by Crythst's Fabric hooks and targeted mixins; listeners must not dispatch
 * events themselves unless they are also on the server thread.</p>
 */
public final class PlayerEvents {
    private static final PlayerEventBus BUS = new PlayerEventBus();
    private static volatile boolean enabled;

    private PlayerEvents() {
    }

    /**
     * Registers a listener for an event type or any supertype.
     *
     * @return an idempotent handle that removes the listener when closed
     */
    public static <E extends PlayerBehaviorEvent> AutoCloseable register(
            Class<E> eventType, Consumer<? super E> listener) {
        return BUS.subscribe(eventType, listener);
    }

    /** Dispatches an event without interpreting its cancelled flag. */
    public static <E extends PlayerBehaviorEvent> E dispatch(E event) {
        if (!active()) {
            return event;
        }
        return BUS.dispatch(event);
    }

    /**
     * Dispatches an event and returns whether it may proceed.
     *
     * <p>This is the check used by hooks that can prevent a vanilla action.</p>
     */
    public static <E extends PlayerBehaviorEvent> boolean fire(E event) {
        if (!active()) {
            return true;
        }
        return BUS.fire(event);
    }

    /** Alias for {@link #fire(PlayerBehaviorEvent)} for call sites that read as a check. */
    public static <E extends PlayerBehaviorEvent> boolean check(E event) {
        return fire(event);
    }

    /** Whether an event has already been cancelled. */
    public static boolean isCancelled(PlayerBehaviorEvent event) {
        return event.cancelled();
    }

    /**
     * Captures the player's current behaviour-relevant state.
     */
    public static PlayerBehaviorSnapshot snapshot(ServerPlayer player) {
        return PlayerBehaviorSnapshot.of(Objects.requireNonNull(player, "player"));
    }

    /** The underlying bus, for advanced wiring and diagnostics. */
    public static PlayerEventBus bus() {
        return BUS;
    }

    /** Whether the optional player-event module has been activated. */
    public static boolean enabled() {
        return active();
    }

    private static boolean active() {
        return enabled && CrythstModules.isEnabled(CrythstModule.PLAYER_EVENTS);
    }

    /** Called by the module activation hook. */
    public static void setEnabled(boolean value) {
        enabled = value;
    }

    /** Removes all registrations. Intended for tests and process shutdown. */
    public static void clear() {
        BUS.clear();
    }
}
