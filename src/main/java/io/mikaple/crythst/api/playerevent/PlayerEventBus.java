package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.Crythst;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.Consumer;

/**
 * Thread-safe, typed dispatch for player behaviour events.
 *
 * <p>Listeners are kept in registration order. A listener registered for a
 * supertype receives events for all matching subtypes, so subscribing to
 * {@link PlayerBehaviorEvent} observes every event. The concrete event type is
 * visited first, followed by its supertypes and interfaces. If a listener is
 * registered for several matching types it runs once per matching registration.</p>
 *
 * <p>Registration and removal are safe from any thread. Dispatch itself must
 * run on the server thread. If a hook is accidentally called from a network
 * thread, the bus logs the offending event once and drops that dispatch instead
 * of disconnecting the player or running unsafe listeners. Listener failures
 * are logged and isolated: they never stop later listeners and never propagate
 * into vanilla code.</p>
 */
public final class PlayerEventBus {
    private final ConcurrentMap<Class<?>, CopyOnWriteArrayList<Consumer<?>>> listeners =
            new ConcurrentHashMap<>();
    private final Set<Class<?>> threadWarnings = ConcurrentHashMap.newKeySet();

    /**
     * Registers a listener for one event type or any supertype.
     *
     * @return an idempotent handle that removes the listener when closed
     */
    public <E extends PlayerBehaviorEvent> AutoCloseable subscribe(
            Class<E> eventType, Consumer<? super E> listener) {
        Objects.requireNonNull(eventType, "eventType");
        Objects.requireNonNull(listener, "listener");

        final CopyOnWriteArrayList<Consumer<?>> bucket =
                listeners.computeIfAbsent(eventType, ignored -> new CopyOnWriteArrayList<>());
        bucket.add(listener);

        final AtomicBoolean closed = new AtomicBoolean();
        return () -> {
            if (closed.compareAndSet(false, true)) {
                bucket.remove(listener);
            }
        };
    }

    /**
     * Dispatches an event and returns it unchanged.
     *
     * <p>All matching listeners run even when one of them cancels. Cancellation
     * is the caller's responsibility to honour.</p>
     */
    public <E extends PlayerBehaviorEvent> E dispatch(E event) {
        Objects.requireNonNull(event, "event");
        if (!requireServerThread(event)) {
            return event;
        }

        dispatchOnServerThread(event);
        return event;
    }

    /**
     * Dispatches an event and reports whether the action may proceed.
     *
     * @return {@code true} when the event was not cancelled
     */
    public <E extends PlayerBehaviorEvent> boolean fire(E event) {
        Objects.requireNonNull(event, "event");
        if (!requireServerThread(event)) {
            return true;
        }
        dispatchOnServerThread(event);
        return !event.cancelled();
    }

    private <E extends PlayerBehaviorEvent> void dispatchOnServerThread(E event) {
        for (Class<?> type : eventTypes(event)) {
            final CopyOnWriteArrayList<Consumer<?>> bucket = listeners.get(type);
            if (bucket == null) {
                continue;
            }
            for (Consumer<?> listener : bucket) {
                try {
                    @SuppressWarnings("unchecked")
                    final Consumer<PlayerBehaviorEvent> typed =
                            (Consumer<PlayerBehaviorEvent>) listener;
                    typed.accept(event);
                } catch (Throwable failure) {
                    Crythst.LOGGER.error(
                            "Player event listener failed for {} ({}); continuing dispatch",
                            event.getClass().getSimpleName(), type.getName(), failure);
                }
            }
        }
    }

    /** Number of registered listeners for a type. Primarily diagnostic. */
    public int listenerCount(Class<?> eventType) {
        final List<Consumer<?>> bucket = listeners.get(eventType);
        return bucket == null ? 0 : bucket.size();
    }

    /** Total number of registrations across all event types. Primarily diagnostic. */
    public int listenerCount() {
        int total = 0;
        for (List<Consumer<?>> bucket : listeners.values()) {
            total += bucket.size();
        }
        return total;
    }

    /**
     * Removes every listener. Intended for tests and process shutdown.
     */
    public void clear() {
        listeners.clear();
    }

    private boolean requireServerThread(PlayerBehaviorEvent event) {
        final var server = event.player() == null ? null : event.player().level().getServer();
        if (server == null || server.isSameThread()) {
            return true;
        }
        if (threadWarnings.add(event.getClass())) {
            Crythst.LOGGER.warn(
                    "Dropping player event {} dispatched from a non-server thread ({})",
                    event.getClass().getSimpleName(), Thread.currentThread().getName());
        }
        return false;
    }

    private static List<Class<?>> eventTypes(PlayerBehaviorEvent event) {
        final Set<Class<?>> types = new LinkedHashSet<>();
        collectTypes(event.getClass(), types);
        return new ArrayList<>(types);
    }

    private static void collectTypes(Class<?> type, Set<Class<?>> output) {
        if (type == null || !output.add(type)) {
            return;
        }
        collectTypes(type.getSuperclass(), output);
        for (Class<?> contract : type.getInterfaces()) {
            collectTypes(contract, output);
        }
    }
}
