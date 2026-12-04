package io.mikaple.crythst.api.world;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionTickSettingsTest {
    @Test
    void defaultsAreSafeAndOptIn() {
        final RegionTickSettings settings = RegionTickSettings.defaults();

        assertEquals(20, settings.intervalTicks());
        assertFalse(settings.autoTick());
        assertFalse(settings.randomTicks());
        assertFalse(settings.blockTicks());
        assertFalse(settings.fluidTicks());
        assertFalse(settings.blockEntityTicks());
        assertEquals(1, settings.maxChunksPerTick());
        assertFalse(settings.hasAutomaticWork());
    }

    @Test
    void automaticWorkRequiresAutoTickAndAKind() {
        assertFalse(RegionTickSettings.DEFAULT.withRandomTicks(true).hasAutomaticWork());
        assertTrue(RegionTickSettings.DEFAULT.withAutoTick(true).withRandomTicks(true)
                .hasAutomaticWork());
        assertTrue(RegionTickSettings.DEFAULT.withAutoTick(true).withBlockTicks(true)
                .hasAutomaticWork());
    }

    @Test
    void dueSchedulingHonoursIntervalAndClockReset() {
        final RegionTickSettings settings = RegionTickSettings.DEFAULT
                .withAutoTick(true)
                .withRandomTicks(true)
                .withIntervalTicks(40);

        assertTrue(RegionTickSchedule.isDue(100L, RegionTickSchedule.NEVER, true, settings));
        assertFalse(RegionTickSchedule.isDue(139L, 100L, true, settings));
        assertTrue(RegionTickSchedule.isDue(140L, 100L, true, settings));
        assertTrue(RegionTickSchedule.isDue(90L, 100L, true, settings),
                "a backwards clock is treated as due");
        assertFalse(RegionTickSchedule.isDue(140L, 100L, false, settings));
        assertFalse(RegionTickSchedule.isDue(140L, 100L, true,
                settings.withAutoTick(false)));
    }

    @Test
    void nextTickTimeRespectsDisabledState() {
        final RegionTickSettings settings = RegionTickSettings.DEFAULT
                .withAutoTick(true).withRandomTicks(true).withIntervalTicks(5);
        assertEquals(RegionTickSchedule.NEVER,
                RegionTickSchedule.nextTickTime(0L, RegionTickSettings.DEFAULT));
        assertEquals(0L, RegionTickSchedule.nextTickTime(RegionTickSchedule.NEVER, settings));
        assertEquals(15L, RegionTickSchedule.nextTickTime(10L, settings));
    }

    @Test
    void nbtRoundTripAndValidation() {
        final RegionTickSettings settings = new RegionTickSettings(
                30, true, true, false, true, false, 8);
        final CompoundTag tag = settings.toTag();

        assertEquals(settings, RegionTickSettings.fromTag(tag));
        assertThrows(IllegalArgumentException.class,
                () -> new RegionTickSettings(0, false, false, false, false, false, 1));
        assertThrows(IllegalArgumentException.class,
                () -> new RegionTickSettings(20, false, false, false, false, false, 0));
    }

    @Test
    void withMethodsReturnIndependentCopies() {
        final RegionTickSettings base = RegionTickSettings.DEFAULT;
        final RegionTickSettings changed = base.withIntervalTicks(5)
                .withMaxChunksPerTick(4)
                .withRandomTicks(true);

        assertEquals(20, base.intervalTicks());
        assertEquals(1, base.maxChunksPerTick());
        assertEquals(5, changed.intervalTicks());
        assertEquals(4, changed.maxChunksPerTick());
        assertTrue(changed.randomTicks());
    }
}
