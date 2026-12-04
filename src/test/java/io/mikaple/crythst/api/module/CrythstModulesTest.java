package io.mikaple.crythst.api.module;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CrythstModulesTest {
    @AfterEach
    void reset() {
        CrythstModules.resetForTests();
    }

    @Test
    void productionStartsWithEverythingDisabled() {
        CrythstModules.initializeDefaults(false);
        assertTrue(CrythstModules.enabled().isEmpty());
        assertFalse(CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME));
    }

    @Test
    void developmentEnablesEveryModule() {
        final AtomicInteger activations = new AtomicInteger();
        for (CrythstModule module : CrythstModule.values()) {
            CrythstModules.install(module, activations::incrementAndGet);
        }

        CrythstModules.initializeDefaults(true);

        assertEquals(CrythstModule.values().length, activations.get());
        assertEquals(CrythstModule.values().length, CrythstModules.enabled().size());
    }

    @Test
    void explicitDisableOverridesDevelopmentDefault() {
        CrythstModules.disable(CrythstModule.PERMISSION);
        CrythstModules.install(CrythstModule.PERMISSION, () -> { });
        CrythstModules.install(CrythstModule.WORLD_RUNTIME, () -> { });

        CrythstModules.initializeDefaults(true);

        assertFalse(CrythstModules.isEnabled(CrythstModule.PERMISSION));
        assertTrue(CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME));
    }

    @Test
    void enableBeforeInstallActivatesWhenInstalled() {
        CrythstModules.enable(CrythstModule.BLUEPRINT);
        CrythstModules.initializeDefaults(false);

        assertFalse(CrythstModules.isEnabled(CrythstModule.BLUEPRINT));
        CrythstModules.install(CrythstModule.BLUEPRINT, () -> { });
        assertTrue(CrythstModules.isEnabled(CrythstModule.BLUEPRINT));
    }

    @Test
    void enableAfterBootstrapActivatesImmediately() {
        CrythstModules.initializeDefaults(false);
        final AtomicInteger activated = new AtomicInteger();
        CrythstModules.install(CrythstModule.PERMISSION, activated::incrementAndGet);

        CrythstModules.enable(CrythstModule.PERMISSION);

        assertEquals(1, activated.get());
        assertTrue(CrythstModules.isEnabled(CrythstModule.PERMISSION));
    }

    @Test
    void onlySelectsExactlyTheRequestedSet() {
        for (CrythstModule module : CrythstModule.values()) {
            CrythstModules.install(module, () -> { });
        }
        CrythstModules.initializeDefaults(true);

        CrythstModules.only(CrythstModule.WORLD_RUNTIME, CrythstModule.PERMISSION);

        assertTrue(CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME));
        assertTrue(CrythstModules.isEnabled(CrythstModule.PERMISSION));
        assertFalse(CrythstModules.isEnabled(CrythstModule.BLUEPRINT));
        assertFalse(CrythstModules.isEnabled(CrythstModule.PLAYER_EVENTS));
    }

    @Test
    void failedActivationDoesNotLeaveTheModuleEnabled() {
        CrythstModules.install(CrythstModule.PLAYER_EVENTS, () -> {
            throw new IllegalStateException("boom");
        });

        CrythstModules.initializeDefaults(false);
        CrythstModules.enable(CrythstModule.PLAYER_EVENTS);

        assertFalse(CrythstModules.isEnabled(CrythstModule.PLAYER_EVENTS));
    }
}
