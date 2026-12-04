package io.mikaple.crythst.client.render.portal;

import io.mikaple.crythst.physics.portal.PortalPlane;
import io.mikaple.crythst.physics.portal.PortalTransform;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PortalViewTransitionTest {

    @Test
    void slerpTakesTheShortArcAcrossTheQuaternionDoubleCover() {
        final Quaternionf from = new Quaternionf();
        final Quaternionf to = new Quaternionf().rotationY((float) Math.toRadians(300.0));
        final Quaternionf middle = PortalViewTransition.shortestSlerp(from, to, 0.5f);
        final Quaternionf expected = new Quaternionf().rotationY((float) Math.toRadians(-30.0));

        assertEquals(1.0, Math.abs(middle.dot(expected)), 1.0e-4,
                "300 degrees must be interpolated as -60 degrees, not +300");
    }

    @Test
    void startOrientationIsMappedThroughThePortalFirst() {
        final PortalPlane entry = new PortalPlane(
                new Vector3d(0.0, 0.0, 0.0),
                new Vector3d(0.0, 0.0, 1.0),
                new Vector3d(1.0, 0.0, 0.0),
                2.0, 3.0);
        final PortalPlane exit = new PortalPlane(
                new Vector3d(10.0, 0.0, 0.0),
                new Vector3d(1.0, 0.0, 0.0),
                new Vector3d(0.0, 0.0, -1.0),
                2.0, 3.0);

        final Quaternionf mapped = PortalViewTransition.mapThroughPortal(
                PortalTransform.between(entry, exit), new Quaternionf());
        final Quaternionf expected = new Quaternionf().rotationY((float) (Math.PI * 0.5));

        assertEquals(1.0, Math.abs(mapped.dot(expected)), 1.0e-4,
                "the entry camera must be rotated by the portal before blending");
    }

    @Test
    void negativeQuaternionRepresentationUsesTheSmallRotation() {
        final Quaternionf from = new Quaternionf();
        final Quaternionf source = new Quaternionf().rotationY((float) Math.toRadians(30.0));
        final Quaternionf to = new Quaternionf(
                -source.x, -source.y, -source.z, -source.w);
        final Quaternionf middle = PortalViewTransition.shortestSlerp(from, to, 0.5f);
        final Quaternionf expected = new Quaternionf().rotationY((float) Math.toRadians(15.0));

        assertEquals(1.0, Math.abs(middle.dot(expected)), 1.0e-4);
    }
}
