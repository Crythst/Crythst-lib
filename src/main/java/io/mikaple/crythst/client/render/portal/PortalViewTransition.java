package io.mikaple.crythst.client.render.portal;

import io.mikaple.crythst.physics.portal.PortalTransform;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.joml.Quaterniond;
import org.joml.Quaternionf;
import org.joml.Vector3d;
import org.joml.Vector3f;

/**
 * Client-side smoothing for the rendered camera orientation after a portal
 * traversal.
 *
 * <p>Portal teleports can change both the player's yaw/pitch and the gravity
 * frame (for example when entering a dimension with a different gravity or a
 * portal plane whose local up differs from world up). The server remains
 * authoritative, but the camera should not snap between those two valid
 * orientations. This class keeps the orientation that was actually rendered on
 * the previous frame, then slerps toward the post-teleport target over a short
 * interval.</p>
 *
 * <p>Only the orientation is blended. Position is already continuous when the
 * eye crosses the plane; the portal pass and collision prediction keep that
 * path smooth.</p>
 */
public final class PortalViewTransition {
    /** Long enough to read as a transition, short enough not to fight input. */
    private static final long DURATION_NANOS = 220_000_000L;

    private static final Quaternionf lastRendered = new Quaternionf();
    private static final Quaternionf start = new Quaternionf();
    private static boolean hasLast;
    private static boolean active;
    private static long startNanos;

    private PortalViewTransition() {
    }

    /**
     * Starts a transition from the previous rendered orientation, first mapped
     * through the portal into the destination frame.
     *
     * <p>Lerping directly from the entry-world orientation to the exit-world
     * orientation makes the camera rotate across the world instead of across
     * the portal. The entry view must be transformed by the same rigid rotation
     * as the player before the two orientations are compared.</p>
     */
    public static void begin(PortalTransform transform) {
        if (active || !hasLast || transform == null) {
            return;
        }
        start.set(mapThroughPortal(transform, lastRendered));
        startNanos = System.nanoTime();
        active = true;
    }

    /**
     * Applies the transition to the main camera state. Call after the gravity
     * frame has been composed so the target includes the new up direction.
     */
    public static void apply(CameraRenderState state) {
        if (state == null || state.orientation == null) {
            return;
        }
        if (!active) {
            lastRendered.set(state.orientation);
            hasLast = true;
            return;
        }
        final long now = System.nanoTime();
        final float linear = Math.min(1.0f,
                Math.max(0.0f, (now - startNanos) / (float) DURATION_NANOS));
        final float alpha = linear * linear * (3.0f - 2.0f * linear);
        final Quaternionf blended = shortestSlerp(start, state.orientation, alpha);
        state.orientation.set(blended);
        updateDerivedState(state);
        lastRendered.set(blended);
        if (linear >= 1.0f) {
            active = false;
        }
    }

    /**
     * Quaternion slerp along the shortest arc.
     *
     * <p>q and -q represent the same orientation. JOML's slerp does not
     * necessarily choose the sign that minimizes the travel, so the target is
     * negated when the dot product is negative. Without this, a portal whose
     * transform crosses the quaternion double cover can spin the camera almost
     * a full turn instead of taking the short route.</p>
     */
    static Quaternionf shortestSlerp(Quaternionf from, Quaternionf to, float alpha) {
        final Quaternionf target = new Quaternionf(to);
        final float dot = from.x * target.x + from.y * target.y
                + from.z * target.z + from.w * target.w;
        if (dot < 0.0f) {
            target.set(-target.x, -target.y, -target.z, -target.w);
        }
        return new Quaternionf(from).slerp(target, alpha);
    }

    /** Maps a world-space camera orientation through the portal rotation. */
    static Quaternionf mapThroughPortal(PortalTransform transform, Quaternionf orientation) {
        final Quaterniond rotation = transform.rotation();
        return new Quaternionf((float) rotation.x, (float) rotation.y,
                (float) rotation.z, (float) rotation.w)
                .mul(orientation)
                .normalize();
    }

    /** Drops all state, for example on disconnect/world change. */
    public static void reset() {
        active = false;
        hasLast = false;
    }

    private static void updateDerivedState(CameraRenderState state) {
        final Vector3f forward = state.orientation.transform(new Vector3f(0.0f, 0.0f, -1.0f));
        final float[] yawPitch = PortalTransform.yawPitch(
                new Vector3d(forward.x, forward.y, forward.z));
        state.yRot = yawPitch[0];
        state.xRot = yawPitch[1];

        final Quaternionf conjugate = state.orientation.conjugate(new Quaternionf());
        state.viewRotationMatrix.rotation(conjugate);

        if (state.cullFrustum != null) {
            final Frustum frustum = new Frustum(state.viewRotationMatrix, state.projectionMatrix);
            frustum.prepare(state.pos.x, state.pos.y, state.pos.z);
            state.cullFrustum.set(frustum);
        }
    }
}
