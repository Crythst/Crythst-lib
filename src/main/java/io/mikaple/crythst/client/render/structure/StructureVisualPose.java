package io.mikaple.crythst.client.render.structure;

import io.mikaple.crythst.integration.fabric.CrythstFabric;
import io.mikaple.crythst.math.Transform3d;
import org.jetbrains.annotations.Nullable;
import org.joml.Vector3d;

/**
 * Client-only visual offset for rendered structures.
 *
 * <p>A structure resting on terrain can sit a fraction of a millimetre inside
 * the world because of contact tolerances. The collision and placement poses
 * must keep that exact value, but the rendered surface can be lifted by a tiny
 * amount to avoid a visible hairline seam. This class is deliberately separate
 * from {@link Transform3d} pose consumers used by physics, collision and
 * interaction.</p>
 */
public final class StructureVisualPose {
    private StructureVisualPose() {
    }

    /** Applies the configured render-only vertical offset to a structure pose. */
    public static @Nullable Transform3d apply(@Nullable Transform3d pose) {
        if (pose == null) {
            return null;
        }
        final double offset = CrythstFabric.config() == null
                ? 0.0 : CrythstFabric.config().structureRenderYOffset;
        return apply(pose, offset);
    }

    /**
     * Applies a specific offset. Exposed for tests and for renderers that
     * already resolved the configuration.
     */
    public static Transform3d apply(Transform3d pose, double offset) {
        if (pose == null) {
            return null;
        }
        if (!(offset > 0.0) || !Double.isFinite(offset)) {
            return pose;
        }
        return Transform3d.of(
                new Vector3d(pose.position()).add(0.0, offset, 0.0),
                pose.rotation());
    }
}
