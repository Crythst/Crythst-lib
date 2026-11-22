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
 * zero at a constant angular rate, {@link #degreesPerSecond()} (default 270°/s,
 * overridable with {@code -Dcrythst.portal.settleSpeed=}). A quarter turn takes
 * 0.33 s and a half turn 0.67 s, so the spin feels the same every time instead
 * of dragging when the roll happens to be large. Because the rotation is about
 * the view axis, the forward direction — and therefore what the player is
 * aiming at — never changes; only the picture spins.</p>
 *
 * <p>The roll is measured against the camera's <em>own</em> up rather than world
 * up: exiting a floor portal leaves the view pointing straight up, where world
 * up projects onto the view axis and the angle would be undefined. The settled
 * up comes from the vanilla orientation, so it is always well defined. It is
 * sampled on the first frame, which is when the total angle — and therefore the
 * duration — becomes known.</p>
 *
 * <p>Pure math: no Minecraft types, so the rate and the axis maths are unit
 * tested without a client.</p>
 */
public final class PortalViewSettle {
    /** Angular rate of the settle, in degrees per second. */
    public static final double DEFAULT_DEGREES_PER_SECOND = 270.0;

    /** Upper bound so a degenerate angle can never spin for seconds. */
    static final long MAX_DURATION_NANOS = 2_000_000_000L;

    private static final double EPSILON_SQUARED = 1.0e-9;

    private static PortalViewSettle current;

    private final Vector3d forward;
    private final Vector3d portalUp;
    private final long startNanos;
    private double roll;
    private long beginNanos;
    private long endNanos = -1L;

    private PortalViewSettle(Vector3d forward, Vector3d portalUp, long startNanos) {
        this.forward = forward;
        this.portalUp = portalUp;
        this.startNanos = startNanos;
        this.beginNanos = startNanos;
    }

    public static double degreesPerSecond() {
        final String configured = System.getProperty("crythst.portal.settleSpeed");
        if (configured == null || configured.isBlank()) {
            return DEFAULT_DEGREES_PER_SECOND;
        }
        try {
            final double speed = Double.parseDouble(configured.trim());
            return Double.isFinite(speed) && speed > 1.0 ? speed : DEFAULT_DEGREES_PER_SECOND;
        } catch (NumberFormatException ignored) {
            return DEFAULT_DEGREES_PER_SECOND;
        }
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
        current = new PortalViewSettle(
                f.normalize(), new Vector3d(portalUp).normalize(), System.nanoTime());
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

    public Vector3d forward() {
        return new Vector3d(forward);
    }

    public Vector3d portalUp() {
        return new Vector3d(portalUp);
    }

    public long startNanos() {
        return startNanos;
    }

    /** Total roll in radians, or {@link Double#NaN} until the first frame samples it. */
    public double roll() {
        return roll;
    }

    /** How long the spin lasts, or -1 until the angle is known. */
    public long durationNanos() {
        return endNanos < 0L ? -1L : endNanos - beginNanos;
    }

    /** Seeds the angle from the first sampled camera up; later samples keep it. */
    private void seed(Vector3dc settledUp, long nowNanos) {
        if (endNanos >= 0L) {
            return;
        }
        roll = rollAngle(forward, settledUp, portalUp);
        final double radiansPerSecond = Math.toRadians(degreesPerSecond());
        final long duration = (long) (Math.abs(roll) / radiansPerSecond * 1.0e9);
        // The spin starts when the first frame samples it, so a settle that is
        // created but never rendered does not eat into its own duration.
        beginNanos = nowNanos;
        endNanos = nowNanos + Math.min(Math.max(1L, duration), MAX_DURATION_NANOS);
    }

    /** Remaining roll factor: 1 at the crossing, 0 once the view is level. */
    public float weight(long nowNanos) {
        if (endNanos < 0L) {
            return 1.0f;
        }
        if (nowNanos >= endNanos) {
            return 0.0f;
        }
        if (nowNanos <= beginNanos) {
            return 1.0f;
        }
        final double t = (double) (nowNanos - beginNanos) / (endNanos - beginNanos);
        return (float) (1.0 - t * t * (3.0 - 2.0 * t));
    }

    public boolean finished(long nowNanos) {
        return endNanos >= 0L && nowNanos >= endNanos;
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
        seed(settledUp, nowNanos);
        final float weight = weight(nowNanos);
        if (weight <= 0.0f) {
            return null;
        }
        final double angle = roll * weight;
        if (Math.abs(angle) < 1.0e-4) {
            return null;
        }
        return dest.rotationAxis(angle, forward.x, forward.y, forward.z);
    }
}
