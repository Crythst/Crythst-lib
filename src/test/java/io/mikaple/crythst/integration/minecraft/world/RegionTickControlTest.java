package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionMicroPlan;
import io.mikaple.crythst.api.world.RegionTickSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionTickControlTest {
    @Test
    void freezeAndStepAreIndependent() {
        final RegionTickControl control = new RegionTickControl();
        assertFalse(control.frozen());
        control.freeze();
        control.step(2);
        assertTrue(control.frozen());
        assertTrue(control.consumeStep());
        assertTrue(control.consumeStep());
        assertFalse(control.consumeStep());
        assertEquals(0, control.stepTicks());
    }

    @Test
    void stepTickMarkerIsClearedAfterTheLevelTick() {
        final RegionTickControl control = new RegionTickControl();
        control.freeze();
        control.step(1);
        assertFalse(control.steppingThisTick());
        control.beginStepTick();
        assertTrue(control.steppingThisTick());
        control.consumeStep();
        control.endStepTick();
        assertFalse(control.steppingThisTick());
        assertEquals(0, control.stepTicks());
    }

    @Test
    void sprintConsumesExactlyTheRequestedTicks() {
        final RegionTickControl control = new RegionTickControl();
        control.sprint(2);
        assertTrue(control.consumeSprint());
        assertTrue(control.consumeSprint());
        assertFalse(control.consumeSprint());
        assertEquals(0, control.sprintTicks());
    }

    @Test
    void rateScalesTheRegionInterval() {
        final RegionTickControl control = new RegionTickControl();
        assertEquals(20, control.effectiveIntervalTicks(20));
        control.rate(10.0F);
        assertEquals(40, control.effectiveIntervalTicks(20));
        control.rate(40.0F);
        assertEquals(10, control.effectiveIntervalTicks(20));
        control.rate(10_000.0F);
        assertEquals(1, control.effectiveIntervalTicks(20));
    }

    @Test
    void rateGateLetsOnlyTheCorrectFractionOfServerTicksThrough() {
        final RegionTickControl control = new RegionTickControl();
        control.rate(5.0F);
        int active = 0;
        for (int i = 0; i < 20; i++) {
            control.beginRateTick();
            if (!control.suspendedThisTick()) {
                active++;
            }
            control.endRateTick();
        }
        assertEquals(5, active);
    }

    @Test
    void vanillaRateLetsEveryTickThrough() {
        final RegionTickControl control = new RegionTickControl();
        for (int i = 0; i < 10; i++) {
            control.beginRateTick();
            assertFalse(control.suspendedThisTick());
            control.endRateTick();
        }
    }

    @Test
    void activeSettingsEnableRandomTicking() {
        final RegionTickSettings settings = RegionTickControl.activeSettings(
                RegionTickSettings.DEFAULT);

        assertTrue(settings.autoTick());
        assertTrue(settings.randomTicks());
        assertEquals(Integer.MAX_VALUE, settings.maxChunksPerTick());
    }

    @Test
    void microStepsAdvanceAndWrapThroughThePlan() {
        final RegionTickControl control = new RegionTickControl();
        assertFalse(control.microEnabled());
        control.enableMicro(RegionMicroPlan.defaults());
        assertTrue(control.microEnabled());
        assertEquals(0, control.currentMicroStep());
        assertEquals(0, control.takeMicroStep());
        assertEquals(1, control.currentMicroStep());
        assertEquals(1, control.takeMicroStep());
        assertEquals(2, control.takeMicroStep());
        assertEquals(3, control.takeMicroStep());
        // Cycle wrapped back to the start.
        assertEquals(0, control.takeMicroStep());
        assertEquals(5L, control.microCursor());
        control.resetMicro();
        assertEquals(0L, control.microCursor());
        control.disableMicro();
        assertFalse(control.microEnabled());
        assertThrows(IllegalStateException.class, control::takeMicroStep);
    }

    @Test
    void visualizationIsOnByDefaultAndCanBeDisabled() {
        final RegionTickControl control = new RegionTickControl();
        assertTrue(control.visualize());
        assertTrue(control.describe().contains("visualize=true"));
        control.visualize(false);
        assertFalse(control.visualize());
        assertTrue(control.describe().contains("visualize=false"));
    }

    @Test
    void lastMicroResultIsClearedWhenMicroStateChanges() {
        final RegionTickControl control = new RegionTickControl();
        assertEquals("", control.lastMicroResult());

        control.lastMicroResult("summary");
        assertEquals("summary", control.lastMicroResult());
        assertTrue(control.describe().contains("lastMicro=summary"));

        control.enableMicro(RegionMicroPlan.defaults());
        assertEquals("", control.lastMicroResult());
        control.lastMicroResult(null);
        assertEquals("", control.lastMicroResult());

        control.lastMicroResult("summary");
        control.resetMicro();
        assertEquals("", control.lastMicroResult());

        control.lastMicroResult("summary");
        control.disableMicro();
        assertEquals("", control.lastMicroResult());
    }
}
