package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerEventBusTest {
    @BeforeEach
    void enableEvents() {
        CrythstModules.install(CrythstModule.PLAYER_EVENTS, () -> { });
        CrythstModules.initializeDefaults(false);
        CrythstModules.enable(CrythstModule.PLAYER_EVENTS);
        PlayerEvents.setEnabled(true);
    }

    @AfterEach
    void clear() {
        PlayerEvents.clear();
        PlayerEvents.setEnabled(false);
        CrythstModules.disable(CrythstModule.PLAYER_EVENTS);
        CrythstModules.resetForTests();
    }

    @Test
    void dispatchesInRegistrationOrderForTheConcreteType() {
        final List<String> calls = new ArrayList<>();
        PlayerEvents.register(TestEvent.class, event -> calls.add("first"));
        PlayerEvents.register(TestEvent.class, event -> calls.add("second"));

        PlayerEvents.dispatch(new TestEvent(true));

        assertEquals(List.of("first", "second"), calls);
    }

    @Test
    void supertypeSubscriptionReceivesConcreteEvents() {
        final List<String> calls = new ArrayList<>();
        PlayerEvents.register(PlayerBehaviorEvent.class, event -> calls.add("base"));
        PlayerEvents.register(TestEvent.class, event -> calls.add("concrete"));

        PlayerEvents.dispatch(new TestEvent(true));

        // The concrete type is visited first, then the interface.
        assertEquals(List.of("concrete", "base"), calls);
    }

    @Test
    void cancellationIsVisibleToLaterListenersAndFire() {
        final List<String> calls = new ArrayList<>();
        PlayerEvents.register(TestEvent.class, event -> {
            calls.add("canceller");
            event.cancel();
        });
        PlayerEvents.register(TestEvent.class, event -> {
            calls.add("observer");
            assertTrue(event.cancelled());
        });

        final TestEvent event = new TestEvent(true);
        assertFalse(PlayerEvents.fire(event));
        assertTrue(event.cancelled());
        assertEquals(List.of("canceller", "observer"), calls);
    }

    @Test
    void listenerFailureIsIsolated() {
        final AtomicInteger later = new AtomicInteger();
        PlayerEvents.register(TestEvent.class, event -> {
            throw new IllegalStateException("boom");
        });
        PlayerEvents.register(TestEvent.class, event -> later.incrementAndGet());

        PlayerEvents.dispatch(new TestEvent(true));

        assertEquals(1, later.get());
    }

    @Test
    void closeHandleIsIdempotentAndRemovesOnlyThatListener() throws Exception {
        final AtomicInteger first = new AtomicInteger();
        final AtomicInteger second = new AtomicInteger();
        final AutoCloseable handle = PlayerEvents.register(TestEvent.class,
                event -> first.incrementAndGet());
        PlayerEvents.register(TestEvent.class, event -> second.incrementAndGet());

        handle.close();
        handle.close();
        PlayerEvents.dispatch(new TestEvent(true));

        assertEquals(0, first.get());
        assertEquals(1, second.get());
    }

    @Test
    void observationalEventsRejectCancellation() {
        final TestEvent event = new TestEvent(false);

        assertFalse(event.cancelable());
        assertThrows(UnsupportedOperationException.class, event::cancel);
        assertFalse(event.cancelled());
    }

    @Test
    void checkIsAnAliasForFire() {
        PlayerEvents.register(TestEvent.class, PlayerBehaviorEvent::cancel);

        assertFalse(PlayerEvents.check(new TestEvent(true)));
        assertTrue(PlayerEvents.check(new TestEvent(false)));
    }

    /**
     * Minimal event used to exercise the bus without constructing a live
     * {@link ServerPlayer}. The bus treats a null player as "no server thread
     * available", which is exactly the unit-test situation.
     */
    private static final class TestEvent implements PlayerBehaviorEvent {
        private final boolean cancelable;
        private boolean cancelled;

        private TestEvent(boolean cancelable) {
            this.cancelable = cancelable;
        }

        @Override
        public ServerPlayer player() {
            return null;
        }

        @Override
        public ServerLevel level() {
            return null;
        }

        @Override
        public long gameTime() {
            return 42L;
        }

        @Override
        public boolean cancelable() {
            return cancelable;
        }

        @Override
        public boolean cancelled() {
            return cancelled;
        }

        @Override
        public void setCancelled(boolean cancelled) {
            if (!cancelable) {
                throw new UnsupportedOperationException("observational");
            }
            this.cancelled = cancelled;
        }
    }
}
