package io.mikaple.crythst.client.region;

import io.mikaple.crythst.network.region.RegionTickState;

import java.util.Objects;

/**
 * Immutable sample of one region's predicted render-animation clock.
 *
 * <p>The clock is reconciled to the server's {@code animationTicks} anchor and
 * then advanced locally from the current client game time. It never reads or
 * mutates world state. A clock is only created for regions that actually change
 * animation behaviour; the identity path returns {@code null} from
 * {@link #at(net.minecraft.world.level.Level, double, double, double)} and
 * {@code NaN} from {@link ClientRegionTickCache#animationTicksAt}.</p>
 *
 * <h2>Prediction semantics</h2>
 * <ul>
 *   <li>Frozen without steps: the clock is constant.</li>
 *   <li>Frozen with steps: advances one tick per elapsed client tick until the
 *       predicted step count is exhausted.</li>
 *   <li>Sprint: advances one tick per elapsed client tick until the predicted
 *       sprint count is exhausted, then falls back to the configured rate.</li>
 *   <li>Rate: advances {@code rate / 20} animation ticks per client tick.</li>
 * </ul>
 */
public final class ClientRegionAnimationClock {
    private final RegionTickState state;
    private final double anchorAnimationTicks;
    private final long anchorClientGameTime;
    private final int remainingSprintTicks;
    private final int remainingStepTicks;

    ClientRegionAnimationClock(RegionTickState state, double anchorAnimationTicks,
                               long anchorClientGameTime, int remainingSprintTicks,
                               int remainingStepTicks) {
        this.state = Objects.requireNonNull(state, "state");
        this.anchorAnimationTicks = anchorAnimationTicks;
        this.anchorClientGameTime = anchorClientGameTime;
        this.remainingSprintTicks = remainingSprintTicks;
        this.remainingStepTicks = remainingStepTicks;
    }

    /** Looks up the active clock for a world position, or {@code null}. */
    public static ClientRegionAnimationClock at(net.minecraft.world.level.Level level,
                                                double x, double y, double z) {
        if (level == null) {
            return null;
        }
        return ClientRegionTickCache.INSTANCE.clockAt(
                level.dimension().identifier(), x, y, z);
    }

    public RegionTickState state() {
        return state;
    }

    public boolean frozen() {
        return state.frozen();
    }

    public float rate() {
        return state.rate();
    }

    /** Whether this clock leaves vanilla animation untouched. */
    public boolean identity() {
        return ClientRegionTickCache.isIdentity(state);
    }

    /** Whether this clock is found and not an identity clock. */
    public boolean active() {
        return !identity();
    }

    /** Predicted animation ticks at the given client game time. */
    public double animationTicks(long clientGameTime, float partialTick) {
        return ClientRegionTickCache.predict(state, anchorAnimationTicks,
                anchorClientGameTime, clientGameTime, partialTick,
                remainingSprintTicks, remainingStepTicks);
    }

    /** Convenience overload using {@code level.getGameTime()}. */
    public double animationTicks(net.minecraft.world.level.Level level, float partialTick) {
        if (level == null) {
            return Double.NaN;
        }
        return animationTicks(level.getGameTime(), partialTick);
    }

    /** Predicted remaining step ticks at the given client game time. */
    public int remainingStepTicksAt(long clientGameTime) {
        return ClientRegionTickCache.remaining(remainingStepTicks,
                clientGameTime - anchorClientGameTime);
    }

    /** Predicted remaining sprint ticks at the given client game time. */
    public int remainingSprintTicksAt(long clientGameTime) {
        return ClientRegionTickCache.remaining(remainingSprintTicks,
                clientGameTime - anchorClientGameTime);
    }

    /** Animation ticks per client tick (0 frozen, 1 sprint/step, rate/20). */
    public double animationScaleAt(long clientGameTime) {
        return ClientRegionTickCache.scale(state, anchorClientGameTime,
                clientGameTime, remainingSprintTicks, remainingStepTicks);
    }
}
