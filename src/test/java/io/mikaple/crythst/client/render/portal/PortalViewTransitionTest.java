package io.mikaple.crythst.client.render.portal;

import org.joml.Quaternionf;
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
