package io.mikaple.crythst.client.render.portal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import io.mikaple.crythst.integration.portal.PortalPlane;
import io.mikaple.crythst.integration.portal.PortalTransform;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * The roll settle keeps the orientation a crossing hands the player and spins it
 * upright at a constant angular rate, without ever changing the view direction.
 */
class PortalViewSettleTest {
    private static final Vector3d WORLD_UP = new Vector3d(0.0, 1.0, 0.0);
    private static final Vector3d FORWARD = new Vector3d(0.0, 0.0, 1.0);
    private static final double DEGREES_PER_SECOND = 270.0;

    @AfterEach
    void clearSettle() {
        PortalViewSettle.clear();
        System.clearProperty("crythst.portal.settleSpeed");
    }

    @Test
    void anOpeningThatKeepsWorldUpNeedsNoRoll() {
        assertEquals(0.0, PortalViewSettle.rollAngle(FORWARD, WORLD_UP, WORLD_UP), 1.0e-9);
    }

    @Test
    void aSidewaysUpRollsAQuarterTurnTheShortWay() {
        final double roll = PortalViewSettle.rollAngle(FORWARD, WORLD_UP, new Vector3d(1.0, 0.0, 0.0));

        assertEquals(-Math.PI / 2.0, roll, 1.0e-9);
    }

    @Test
    void anUpsideDownUpRollsAHalfTurn() {
        final double roll = PortalViewSettle.rollAngle(FORWARD, WORLD_UP, new Vector3d(0.0, -1.0, 0.0));

        assertEquals(Math.PI, Math.abs(roll), 1.0e-9);
    }

    @Test
    void theFullRollTurnsTheSettledUpOntoThePortalUp() {
        PortalViewSettle.start(FORWARD, new Vector3d(1.0, 0.0, 0.0));
        final PortalViewSettle settle = PortalViewSettle.current();

        assertNotNull(settle);
        final Quaterniond rotation = settle.rotation(settle.startNanos(), WORLD_UP, new Quaterniond());

        assertNotNull(rotation);
        final Vector3d rotatedUp = rotation.transform(new Vector3d(WORLD_UP), new Vector3d());
        assertEquals(1.0, rotatedUp.x, 1.0e-6);
        assertEquals(0.0, rotatedUp.y, 1.0e-6);
        assertEquals(0.0, rotatedUp.z, 1.0e-6);
    }

    @Test
    void theRotationNeverTouchesTheViewDirection() {
        PortalViewSettle.start(
                new Vector3d(0.0, 0.0, 1.0).normalize(),
                new Vector3d(1.0, 1.0, 0.0).normalize());
        final PortalViewSettle settle = PortalViewSettle.current();

        assertNotNull(settle);
        final Quaterniond rotation = settle.rotation(settle.startNanos(), WORLD_UP, new Quaterniond());

        assertNotNull(rotation);
        final Vector3d forward = rotation.transform(new Vector3d(FORWARD), new Vector3d());
        assertEquals(0.0, forward.x, 1.0e-6);
        assertEquals(0.0, forward.y, 1.0e-6);
        assertEquals(1.0, forward.z, 1.0e-6);
    }

    @Test
    void aQuarterTurnLastsAsLongAsTheConfiguredRateNeeds() {
        PortalViewSettle.start(FORWARD, new Vector3d(1.0, 0.0, 0.0));
        final PortalViewSettle settle = PortalViewSettle.current();

        assertNotNull(settle);
        assertTrue(settle.durationNanos() < 0L, "duration is unknown before the first frame");
        settle.rotation(settle.startNanos(), WORLD_UP, new Quaterniond());

        assertEquals(90.0 / DEGREES_PER_SECOND * 1.0e9, settle.durationNanos(), 1.0e6);
    }

    @Test
    void aHalfTurnTakesTwiceAsLongAsAQuarterTurn() {
        PortalViewSettle.start(FORWARD, new Vector3d(1.0, 0.0, 0.0));
        final PortalViewSettle quarter = PortalViewSettle.current();
        assertNotNull(quarter);
        quarter.rotation(quarter.startNanos(), WORLD_UP, new Quaterniond());
        final long quarterNanos = quarter.durationNanos();

        PortalViewSettle.clear();
        PortalViewSettle.start(FORWARD, new Vector3d(0.0, -1.0, 0.0));
        final PortalViewSettle half = PortalViewSettle.current();
        assertNotNull(half);
        half.rotation(half.startNanos(), WORLD_UP, new Quaterniond());

        assertEquals(2.0 * quarterNanos, half.durationNanos(), 1.0e6);
    }

    @Test
    void theRateCanBeOverridden() {
        System.setProperty("crythst.portal.settleSpeed", "540");
        PortalViewSettle.start(FORWARD, new Vector3d(1.0, 0.0, 0.0));
        final PortalViewSettle settle = PortalViewSettle.current();

        assertNotNull(settle);
        settle.rotation(settle.startNanos(), WORLD_UP, new Quaterniond());

        assertEquals(90.0 / 540.0 * 1.0e9, settle.durationNanos(), 1.0e6);
        assertEquals(540.0, PortalViewSettle.degreesPerSecond(), 1.0e-9);
    }

    @Test
    void weightStartsAtOneAndDecaysWithSmoothstep() {
        final long start = 1_000_000_000L;
        PortalViewSettle.start(FORWARD, new Vector3d(1.0, 0.0, 0.0));
        final PortalViewSettle settle = PortalViewSettle.current();

        assertNotNull(settle);
        // Seed the angle at a known instant so the curve is deterministic.
        settle.rotation(start, WORLD_UP, new Quaterniond());
        final long duration = settle.durationNanos();

        assertEquals(1.0f, settle.weight(start), 1.0e-6);
        assertEquals(0.5f, settle.weight(start + duration / 2), 1.0e-6);
        assertEquals(0.0f, settle.weight(start + duration), 1.0e-6);
        assertTrue(settle.finished(start + duration));
        assertNull(settle.rotation(start + duration, WORLD_UP, new Quaterniond()));
    }

    @Test
    void aLookStraightUpStillSettlesBecauseTheSettledUpIsTheCameraUp() {
        final Vector3d straightUp = new Vector3d(0.0, 1.0, 0.0);
        // Vanilla's up for a vertical view is derived from the yaw.
        final Vector3d cameraUp = new Vector3d(1.0, 0.0, 0.0);
        final Vector3d portalUp = new Vector3d(0.0, 0.0, -1.0);

        final double roll = PortalViewSettle.rollAngle(straightUp, cameraUp, portalUp);

        assertEquals(Math.PI / 2.0, Math.abs(roll), 1.0e-9);
    }

    @Test
    void worldUpIsNotUsedWhenTheViewIsParallelToIt() {
        // Sanity check for why the angle takes an explicit settled up: world up
        // projects to nothing here, so the calculation must fall back.
        assertEquals(0.0, PortalViewSettle.rollAngle(
                new Vector3d(0.0, 1.0, 0.0), WORLD_UP, new Vector3d(0.0, 0.0, -1.0)), 1.0e-9);
    }

    @Test
    void aWallToFloorCrossingProducesASettleThatSpinsThePicture() {
        // Wall portal facing +Z, floor portal facing +Y with +X as its up.
        final PortalPlane wall = new PortalPlane(
                new Vector3d(0.0, 64.0, 0.0), new Vector3d(0.0, 0.0, 1.0),
                new Vector3d(1.0, 0.0, 0.0), 2.0, 3.0);
        final PortalPlane floor = new PortalPlane(
                new Vector3d(8.0, 60.0, 0.0), new Vector3d(0.0, 1.0, 0.0),
                new Vector3d(1.0, 0.0, 0.0), 2.0, 3.0);
        final PortalTransform transform = PortalTransform.between(wall, floor);

        final Vector3d mappedForward = transform.transformDirection(new Vector3d(0.0, 0.0, 1.0));
        final Vector3d carriedUp = transform.transformDirection(new Vector3d(0.0, 1.0, 0.0));

        PortalViewSettle.start(mappedForward, transform);
        final PortalViewSettle settle = PortalViewSettle.current();

        assertNotNull(settle);
        // The settle must follow the crossing exactly: forward through the
        // portal, up carried through the portal.
        assertEquals(mappedForward.x, settle.forward().x, 1.0e-6);
        assertEquals(mappedForward.y, settle.forward().y, 1.0e-6);
        assertEquals(mappedForward.z, settle.forward().z, 1.0e-6);
        assertEquals(1.0, carriedUp.dot(settle.portalUp()), 1.0e-6);
        // Vanilla would render this exit upright; the settle keeps the roll the
        // floor opening implies instead.
        final Vector3d cameraUp = new Vector3d(0.0, 0.0, 1.0);
        final Quaterniond rotation = settle.rotation(
                settle.startNanos(), cameraUp, new Quaterniond());
        assertNotNull(rotation);
        assertTrue(Math.abs(settle.roll()) > 1.0e-3, "the exit roll must be non-zero");
    }

    @Test
    void startReplacesAnEarlierSettle() {
        PortalViewSettle.start(FORWARD, WORLD_UP);
        final PortalViewSettle first = PortalViewSettle.current();
        PortalViewSettle.start(new Vector3d(0.0, 0.0, -1.0), new Vector3d(1.0, 0.0, 0.0));
        final PortalViewSettle second = PortalViewSettle.current();

        assertNotNull(first);
        assertNotNull(second);
        assertEquals(-1.0, second.forward().z, 1.0e-6);
    }
}
