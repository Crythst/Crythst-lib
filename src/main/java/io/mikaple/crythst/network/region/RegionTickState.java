package io.mikaple.crythst.network.region;

import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.WorldRegion;

import java.util.Objects;

/**
 * One region's authoritative tick state on the wire.
 *
 * <p>{@code animationTicks} is the server's accumulated render-animation clock
 * for the region. It is not the level game time: it stops while the region is
 * frozen and advances at the region's effective rate otherwise. The client uses
 * it as the reconciliation anchor for local prediction.</p>
 *
 * <p>Bounds are inclusive and use the same WN-ES + optional Y convention as
 * {@link RegionBounds}. A missing Y range means the region matches every Y.</p>
 *
 * <p>{@code visualize} is a diagnostic flag: when true the client draws every
 * entity inside the region as a translucent colored glass block. It never
 * changes authoritative world state.</p>
 */
public record RegionTickState(
        String name,
        RegionBounds bounds,
        boolean enabled,
        boolean frozen,
        float rate,
        int sprintTicks,
        int stepTicks,
        double animationTicks,
        boolean visualize
) {
    public RegionTickState {
        name = WorldRegion.validateName(name);
        bounds = Objects.requireNonNull(bounds, "bounds");
        if (!Float.isFinite(rate) || rate < 0.0F || rate > RegionTickSyncProtocol.MAX_RATE) {
            throw new IllegalArgumentException("invalid region tick rate: " + rate);
        }
        if (sprintTicks < 0 || sprintTicks > RegionTickSyncProtocol.MAX_SPRINT_TICKS) {
            throw new IllegalArgumentException("invalid sprint ticks: " + sprintTicks);
        }
        if (stepTicks < 0 || stepTicks > RegionTickSyncProtocol.MAX_STEP_TICKS) {
            throw new IllegalArgumentException("invalid step ticks: " + stepTicks);
        }
        if (!Double.isFinite(animationTicks)
                || animationTicks < 0.0
                || animationTicks > RegionTickSyncProtocol.MAX_ANIMATION_TICKS) {
            throw new IllegalArgumentException("invalid animation ticks: " + animationTicks);
        }
    }

    /** Whether the position is inside these bounds (Y is ignored without a Y range). */
    public boolean contains(int x, int y, int z) {
        return bounds.contains(x, y, z);
    }

    /** Whether the chunk column overlaps these bounds horizontally. */
    public boolean containsChunk(int chunkX, int chunkZ) {
        return bounds.containsChunk(chunkX, chunkZ);
    }

    /** True when this state has an active sprint or step countdown. */
    public boolean hasActiveCounters() {
        return sprintTicks > 0 || stepTicks > 0;
    }

    /**
     * Equality of everything that changes the interpretation of the animation
     * clock, excluding the continuously advancing anchor and the countdowns.
     * Servers use this to avoid broadcasting pure animation progress.
     */
    public boolean sameStructure(RegionTickState other) {
        return other != null
                && name.equals(other.name)
                && bounds.equals(other.bounds)
                && enabled == other.enabled
                && frozen == other.frozen
                && Float.compare(rate, other.rate) == 0
                && visualize == other.visualize;
    }
}
