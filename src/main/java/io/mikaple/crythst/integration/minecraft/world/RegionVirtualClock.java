package io.mikaple.crythst.integration.minecraft.world;

/**
 * Per-region virtual tick clock used by controlled region ticks.
 *
 * <p>The first controlled tick anchors to the current world game time. Every
 * following controlled tick advances exactly one tick, independent of how many
 * real server ticks pass between updates (autostep spreads one controlled tick
 * across many server ticks and must still preserve vanilla tick delays).</p>
 */
final class RegionVirtualClock {
    private boolean initialized;
    private long time;

    /** Returns the previous tick time + 1, or {@code globalTime} on first use. */
    long next(long globalTime) {
        if (!initialized) {
            initialized = true;
            time = globalTime;
        } else {
            time++;
        }
        return time;
    }
}
