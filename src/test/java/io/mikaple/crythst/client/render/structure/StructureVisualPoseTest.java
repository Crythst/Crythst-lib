package io.mikaple.crythst.client.render.structure;

import io.mikaple.crythst.math.Transform3d;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StructureVisualPoseTest {
    @Test
    void appliesOnlyAWorldYOffsetAndKeepsRotation() {
        final Transform3d pose = Transform3d.of(new Vector3d(1.0, 2.0, 3.0),
                new Quaterniond().rotateY(Math.toRadians(25.0)));

        final Transform3d lowered = StructureVisualPose.apply(pose, -0.0001);

        assertEquals(1.0, lowered.position().x, 1.0e-12);
        assertEquals(1.9999, lowered.position().y, 1.0e-12);
        assertEquals(3.0, lowered.position().z, 1.0e-12);
        assertTrue(Math.abs(pose.rotation().dot(lowered.rotation())) > 1.0 - 1.0e-12,
                "render offset must not change the structure rotation");
    }

    @Test
    void positiveOffsetStillRaisesTheVisualPose() {
        final Transform3d pose = Transform3d.of(new Vector3d(0.0, 2.0, 0.0));
        assertEquals(2.0001, StructureVisualPose.apply(pose, 0.0001).position().y, 1.0e-12);
    }

    @Test
    void zeroOffsetKeepsTheOriginalPoseInstance() {
        final Transform3d pose = Transform3d.of(new Vector3d(1.0, 2.0, 3.0));
        assertSame(pose, StructureVisualPose.apply(pose, 0.0));
        assertSame(pose, StructureVisualPose.apply(pose, Double.NaN));
    }
}
