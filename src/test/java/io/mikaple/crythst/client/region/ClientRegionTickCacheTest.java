package io.mikaple.crythst.client.region;

import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.network.region.RegionTickState;
import io.mikaple.crythst.network.region.RegionTickStatePayload;
import net.minecraft.SharedConstants;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ClientRegionTickCacheTest {
    private static final Identifier OVERWORLD =
            Identifier.fromNamespaceAndPath("minecraft", "overworld");
    private static final Identifier NETHER =
            Identifier.fromNamespaceAndPath("minecraft", "the_nether");
    private static final double DELTA = 1.0e-9;

    @BeforeAll
    static void bootstrapMinecraft() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void looksUpByDimensionAndHonoursXzOnlyBounds() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        final RegionTickState flat = state("flat", RegionBounds.xzOnly(0, 0, 15, 15),
                false, 20.0F, 0, 0, 0.0);
        final RegionTickState cube = state("cube", new RegionBounds(100, 100, 101, 101, 10, 12),
                false, 20.0F, 0, 0, 0.0);

        assertTrue(cache.apply(full(1L, OVERWORLD, flat, cube), 0L, OVERWORLD));

        assertEquals("flat", cache.regionAt(OVERWORLD, 4.9, -500.0, 7.9).orElseThrow().name());
        assertEquals("flat", cache.regionAt(OVERWORLD, 4.9, 500.0, 7.9).orElseThrow().name());
        assertTrue(cache.regionAt(OVERWORLD, 16.0, 0.0, 0.0).isEmpty());
        assertEquals("cube", cache.regionAt(OVERWORLD, 100.0, 10.0, 100.0).orElseThrow().name());
        assertTrue(cache.regionAt(OVERWORLD, 100.0, 13.0, 100.0).isEmpty());
        assertTrue(cache.regionAt(NETHER, 100.0, 10.0, 100.0).isEmpty());
    }

    @Test
    void frozenClockDoesNotAdvance() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("ice", new RegionBounds(0, 0, 1, 1, 0, 1),
                        true, 20.0F, 0, 0, 5.25)), 0L, OVERWORLD));

        assertEquals(5.25, cache.animationTicksAt(OVERWORLD, 0L, 0.5, 0.5, 0.5, 0.0F), DELTA);
        assertEquals(5.25, cache.animationTicksAt(OVERWORLD, 1000L, 0.5, 0.5, 0.5, 0.9F), DELTA);
        assertTrue(cache.isFrozenAt(OVERWORLD, 0.5, 0.5, 0.5));
        assertNotNull(cache.clockAt(OVERWORLD, 0.5, 0.5, 0.5));
    }

    @Test
    void rateClockAdvancesAtRateOverVanillaRate() {
        final ClientRegionTickCache slow = new ClientRegionTickCache();
        assertTrue(slow.apply(full(1L, OVERWORLD,
                state("slow", box(), false, 10.0F, 0, 0, 0.0)), 0L, OVERWORLD));
        assertEquals(5.0, slow.animationTicksAt(OVERWORLD, 10L, 0.5, 0.5, 0.5, 0.0F), DELTA);

        final ClientRegionTickCache fast = new ClientRegionTickCache();
        assertTrue(fast.apply(full(1L, OVERWORLD,
                state("fast", box(), false, 40.0F, 0, 0, 0.0)), 0L, OVERWORLD));
        assertEquals(20.0, fast.animationTicksAt(OVERWORLD, 10L, 0.5, 0.5, 0.5, 0.0F), DELTA);
    }

    @Test
    void sprintAdvancesOnePerTickThenFallsBackToRate() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("sprint", box(), false, 5.0F, 4, 0, 0.0)), 0L, OVERWORLD));

        assertEquals(2.0, cache.animationTicksAt(OVERWORLD, 2L, 0.5, 0.5, 0.5, 0.0F), DELTA);
        assertEquals(4.0, cache.animationTicksAt(OVERWORLD, 4L, 0.5, 0.5, 0.5, 0.0F), DELTA);
        assertEquals(5.5, cache.animationTicksAt(OVERWORLD, 10L, 0.5, 0.5, 0.5, 0.0F), DELTA);

        final ClientRegionAnimationClock clock = cache.clockAt(OVERWORLD, 0.5, 0.5, 0.5);
        assertNotNull(clock);
        assertEquals(2, clock.remainingSprintTicksAt(2L));
        assertEquals(0, clock.remainingSprintTicksAt(4L));
    }

    @Test
    void frozenStepAdvancesOnePerPredictedStepOnly() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("step", box(), true, 20.0F, 0, 3, 10.0)), 0L, OVERWORLD));

        assertEquals(12.0, cache.animationTicksAt(OVERWORLD, 2L, 0.5, 0.5, 0.5, 0.0F), DELTA);
        assertEquals(13.0, cache.animationTicksAt(OVERWORLD, 2L, 0.5, 0.5, 0.5, 1.0F), DELTA);
        assertEquals(13.0, cache.animationTicksAt(OVERWORLD, 100L, 0.5, 0.5, 0.5, 0.0F), DELTA);

        final ClientRegionAnimationClock clock = cache.clockAt(OVERWORLD, 0.5, 0.5, 0.5);
        assertNotNull(clock);
        assertEquals(2, clock.remainingStepTicksAt(1L));
        assertEquals(0, clock.remainingStepTicksAt(5L));
    }

    @Test
    void reconcilesToEachPayloadAndRejectsStaleSequences() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("r", box(), false, 10.0F, 0, 0, 100.0)), 0L, OVERWORLD));
        assertEquals(105.0, cache.animationTicksAt(OVERWORLD, 10L, 0.5, 0.5, 0.5, 0.0F), DELTA);

        assertTrue(cache.apply(full(2L, OVERWORLD,
                state("r", box(), false, 10.0F, 0, 0, 130.0)), 12L, OVERWORLD));
        assertEquals(130.0, cache.animationTicksAt(OVERWORLD, 12L, 0.5, 0.5, 0.5, 0.0F), DELTA);
        assertEquals(132.5, cache.animationTicksAt(OVERWORLD, 17L, 0.5, 0.5, 0.5, 0.0F), DELTA);

        assertFalse(cache.apply(full(1L, OVERWORLD,
                state("r", box(), false, 10.0F, 0, 0, 1.0)), 20L, OVERWORLD));
        assertEquals(2L, cache.lastSequence());
        assertEquals(132.5, cache.animationTicksAt(OVERWORLD, 17L, 0.5, 0.5, 0.5, 0.0F), DELTA);
    }

    @Test
    void rejectsSameSequenceWrongDimensionAndOutOfOrderPayloads() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(5L, OVERWORLD,
                state("r", box(), true, 20.0F, 0, 0, 0.0)), 0L, OVERWORLD));

        assertFalse(cache.apply(full(5L, OVERWORLD,
                state("r", box(), false, 20.0F, 0, 0, 0.0)), 0L, OVERWORLD));
        assertFalse(cache.apply(full(4L, OVERWORLD,
                state("r", box(), false, 20.0F, 0, 0, 0.0)), 0L, OVERWORLD));
        // Wrong dimension is rejected before the sequence is consumed.
        assertFalse(cache.apply(full(99L, NETHER,
                state("n", box(), true, 20.0F, 0, 0, 0.0)), 0L, OVERWORLD));
        assertEquals(5L, cache.lastSequence());
        assertTrue(cache.regionAt(OVERWORLD, 0.5, 0.5, 0.5).isPresent());
    }

    @Test
    void newerSequenceWithOlderGameTimeSnapsInsteadOfExtrapolatingBackwards() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(new RegionTickStatePayload(1L, true, OVERWORLD, 100L,
                List.of(state("r", box(), true, 20.0F, 0, 0, 0.0))), 0L, OVERWORLD));

        assertTrue(cache.apply(new RegionTickStatePayload(2L, true, OVERWORLD, 50L,
                List.of(state("r", box(), true, 20.0F, 0, 0, 10.0))), 5L, OVERWORLD));

        assertEquals(10.0, cache.animationTicksAt(OVERWORLD, 5L, 0.5, 0.5, 0.5, 0.0F), DELTA);
        assertTrue(cache.statusText().contains("timeRegressions=1"), cache.statusText());
    }

    @Test
    void fullSnapshotRemovesMissingRegionsButDeltaDoesNot() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("a", box(), true, 20.0F, 0, 0, 0.0),
                state("b", new RegionBounds(10, 10, 11, 11, 0, 1),
                        true, 20.0F, 0, 0, 0.0)), 0L, OVERWORLD));
        assertEquals(2, cache.size());

        assertTrue(cache.apply(new RegionTickStatePayload(2L, false, OVERWORLD, 1L,
                List.of(state("a", box(), true, 20.0F, 0, 0, 1.0))), 1L, OVERWORLD));
        assertEquals(2, cache.size());

        assertTrue(cache.apply(full(3L, OVERWORLD,
                state("a", box(), true, 20.0F, 0, 0, 2.0)), 2L, OVERWORLD));
        assertEquals(1, cache.size());
        assertTrue(cache.get(OVERWORLD, "b").isEmpty());
    }

    @Test
    void dimensionChangeClearsTheOldDimension() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("overworld", box(), true, 20.0F, 0, 0, 0.0)), 0L, OVERWORLD));

        assertTrue(cache.apply(full(2L, NETHER,
                state("nether", new RegionBounds(0, 0, 1, 1, 0, 1),
                        true, 20.0F, 0, 0, 0.0)), 0L, NETHER));

        assertEquals(NETHER, cache.activeDimension());
        assertEquals(1, cache.size());
        assertTrue(cache.get(OVERWORLD, "overworld").isEmpty());
        assertTrue(cache.regionAt(NETHER, 0.5, 0.5, 0.5).isPresent());
    }

    @Test
    void identityPathLeavesVanillaAlone() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("normal", box(), false, 20.0F, 0, 0, 50.0)), 0L, OVERWORLD));

        assertTrue(Double.isNaN(cache.animationTicksAt(OVERWORLD, 10L, 0.5, 0.5, 0.5, 0.0F)));
        assertTrue(Double.isNaN(cache.animationScaleAt(OVERWORLD, 10L, 0.5, 0.5, 0.5)));
        assertNull(cache.clockAt(OVERWORLD, 0.5, 0.5, 0.5));
        assertTrue(cache.regionAt(OVERWORLD, 0.5, 0.5, 0.5).isPresent());

        assertTrue(Double.isNaN(cache.animationTicksAt(OVERWORLD, 10L, 100.0, 0.5, 0.5, 0.0F)));
        assertNull(cache.clockAt(OVERWORLD, 100.0, 0.5, 0.5));
    }

    @Test
    void disabledRegionsAreIgnoredByFreezeAndAnimation() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        final RegionTickState disabled = new RegionTickState(
                "disabled", box(), false, true, 5.0F, 0, 0, 10.0, false,
                false, -1, 0, List.of(), List.of(), "");
        assertTrue(cache.apply(full(1L, OVERWORLD, disabled), 0L, OVERWORLD));

        assertFalse(cache.isFrozenAt(OVERWORLD, 0.5, 0.5, 0.5));
        assertTrue(Double.isNaN(cache.animationTicksAt(OVERWORLD, 5L, 0.5, 0.5, 0.5, 0.0F)));
        assertNull(cache.clockAt(OVERWORLD, 0.5, 0.5, 0.5));
    }

    @Test
    void overlappingFrozenRegionWinsOverSlowerRegion() {
        final ClientRegionTickCache cache = new ClientRegionTickCache();
        assertTrue(cache.apply(full(1L, OVERWORLD,
                state("slow", box(), false, 5.0F, 0, 0, 0.0),
                state("frozen", box(), true, 20.0F, 0, 0, 20.0)), 0L, OVERWORLD));

        assertTrue(cache.isFrozenAt(OVERWORLD, 0.5, 0.5, 0.5));
        assertEquals(20.0, cache.animationTicksAt(OVERWORLD, 100L, 0.5, 0.5, 0.5, 0.0F), DELTA);
    }

    private static RegionTickState state(String name, RegionBounds bounds, boolean frozen,
                                         float rate, int sprintTicks, int stepTicks,
                                         double animationTicks) {
        return new RegionTickState(name, bounds, true, frozen, rate,
                sprintTicks, stepTicks, animationTicks, false,
                false, -1, 0, List.of(), List.of(), "");
    }

    private static RegionBounds box() {
        return new RegionBounds(0, 0, 1, 1, 0, 1);
    }

    private static RegionTickStatePayload full(long sequence, Identifier dimension,
                                               RegionTickState... states) {
        return new RegionTickStatePayload(sequence, true, dimension, sequence, List.of(states));
    }
}
