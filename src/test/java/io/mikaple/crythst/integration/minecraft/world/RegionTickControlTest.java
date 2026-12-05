package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionTickSettings;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
}
