package io.mikaple.crythst.client.render.portal;

import io.mikaple.crythst.integration.portal.PortalTransform;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.joml.Vector3dc;

/**
 * One-shot camera roll that settles the view back to upright after a crossing.
 *
 * <p>Yaw and pitch cannot carry roll, so a crossing between openings with
 * different orientations (a wall portal linked to a floor portal, for example)
 * hands the player a view direction but no roll. Vanilla always renders with its
 * own up vector, which means the picture is "corrected" the instant the crossing
 * happens. {@code Portal}'s behaviour is the opposite: you come out of the
 * opening still rotated with it, and the view swings upright from there.</p>
 *
 * <p>The settle keeps the roll the openings imply — the entry up carried through
 * the portal, {@code transform.transformDirection(0, 1, 0)} — and decays it to
 * zero over {@link #DURATION_NANOS} with a smoothstep weight. Because the
 * rotation is about the view axis, the forward direction, and therefore what the
 * player is aiming at, never changes; only the picture spins.</p>
 *
 * <p>The roll is measured against the camera's <em>own</em> up rather than world
 * up: exiting a floor portal leaves the view pointing straight up, where world
 * up projects to nothing and the angle would be undefined. The settled up comes
 * from the vanilla orientation, so it is always well defined.</p>
 *
 * <p>Pure math: no Minecraft types, so the curve and the axis maths are unit
 * tested without a client.</p>
 *
 * @param forward  unit view direction at the moment of the crossing
 * @param portalUp up carried through the portal, normalised but not projected;
 *                 the roll is always evaluated perpendicular to the live forward
 * @param startNanos {@link System#nanoTime()} of the crossing
 */
public record PortalViewSettle(Vector3d forward, Vector3d portalUp, long startNanos) {
    /** How long the view keeps spinning after a crossing. */
    public static final long DURATION_NANOS = 600_000_000L;

    private static final double EPSILON_SQUARED = 1.0e-9;

    private static PortalViewSettle current;

    public PortalViewSettle {
        forward = new Vector3d(forward).normalize();
        portalUp = new Vector3d(portalUp).normalize();
    }

    /**
     * Starts (or restarts) the settle for a crossing whose entry up is carried
     * through {@code transform}.
     *
     * @param forward the view direction <em>after</em> the crossing, in the
     *                exit world (i.e. already transformed)
     */
    public static void start(Vector3dc forward, PortalTransform transform) {
        if (transform == null) {
            return;
        }
        start(forward, transform.transformDirection(new Vector3d(0.0, 1.0, 0.0)));
    }

    /** Starts (or restarts) the settle from an explicit forward and up. */
    public static void start(Vector3dc forward, Vector3dc portalUp) {
        if (forward == null || portalUp == null) {
            return;
        }
        final Vector3d f = new Vector3d(forward);
        if (f.lengthSquared() < EPSILON_SQUARED) {
            return;
        }
        current = new PortalViewSettle(f, new Vector3d(portalUp), System.nanoTime());
    }

    /** The settle in progress, or {@code null} when the view is already level. */
    public static PortalViewSettle current() {
        final PortalViewSettle settle = current;
        if (settle == null) {
            return null;
        }
        if (settle.finished(System.nanoTime())) {
            current = null;
            return null;
        }
        return settle;
    }

    public static void clear() {
        current = null;
    }

    /**
     * Signed angle, about {@code forward}, that carries the camera's settled up
     * onto {@code portalUp}, both projected perpendicular to the view.
     *
     * @return the angle in radians, or 0 when either up is parallel to the view
     *         (roll is undefined then)
     */
    public static double rollAngle(Vector3dc forward, Vector3dc settledUp, Vector3dc portalUp) {
        final Vector3d f = new Vector3d(forward);
        if (f.lengthSquared() < EPSILON_SQUARED) {
            return 0.0;
        }
        f.normalize();
        final Vector3d settled = perpendicular(f, settledUp);
        final Vector3d target = perpendicular(f, portalUp);
        if (settled == null || target == null) {
            return 0.0;
        }
        final double sin = new Vector3d(settled).cross(target).dot(f);
        final double cos = settled.dot(target);
        return Math.atan2(sin, cos);
    }

    /** @return the component of {@code direction} perpendicular to {@code axis}, or null */
    private static Vector3d perpendicular(Vector3d axis, Vector3dc direction) {
        final Vector3d out = new Vector3d(direction);
        out.fma(-out.dot(axis), axis);
        if (out.lengthSquared() < EPSILON_SQUARED) {
            return null;
        }
        return out.normalize();
    }

    /** Remaining roll factor: 1 at the crossing, 0 once the view is level. */
    public float weight(long nowNanos) {
        final long elapsed = nowNanos - startNanos;
        if (elapsed <= 0L) {
            return 1.0f;
        }
        if (elapsed >= DURATION_NANOS) {
            return 0.0f;
        }
        final double t = (double) elapsed / DURATION_NANOS;
        return (float) (1.0 - t * t * (3.0 - 2.0 * t));
    }

    public boolean finished(long nowNanos) {
        return nowNanos - startNanos >= DURATION_NANOS;
    }

    /**
     * Rotation about this settle's forward by the remaining roll.
     *
     * @param settledUp the camera's current up, derived from the vanilla
     *                  orientation
     * @return the rotation to left-multiply onto that orientation, or
     *         {@code null} when the settle is over or has nothing to spin
     */
    public Quaterniond rotation(long nowNanos, Vector3dc settledUp, Quaterniond dest) {
        final float weight = weight(nowNanos);
        if (weight <= 0.0f) {
            return null;
        }
        final double roll = rollAngle(forward, settledUp, portalUp);
        if (Math.abs(roll * weight) < 1.0e-4) {
            return null;
        }
        return dest.rotationAxis(roll * weight, forward.x, forward.y, forward.z);
    }
}
