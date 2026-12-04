package io.mikaple.crythst.api.world;

import java.util.Objects;

/**
 * Pure interval-scheduling helpers shared by the runtime and tests.
 *
 * <p>Game time is the level's monotonically increasing tick counter. A region
 * becomes due when at least {@link RegionTickSettings#intervalTicks()} game
 * ticks have elapsed since its last pass. A negative {@code lastTick} means
 * "never observed"; callers should treat that as due (the runtime records the
 * observation instead of ticking a brand-new region immediately). A clock that
 * moves backwards (for example a world reload) is also treated as due.</p>
 */
public final class RegionTickSchedule {
    /** Sentinel for a region that has not been observed yet. */
    public static final long NEVER = Long.MIN_VALUE;

    private RegionTickSchedule() {
    }

    /**
     * Whether an automatic pass should run now.
     *
     * @param gameTime current level game time
     * @param lastTick game time of the previous pass, or {@link #NEVER}
     * @param enabled  region enabled flag
     * @param settings region tick settings
     */
    public static boolean isDue(long gameTime, long lastTick, boolean enabled,
                                RegionTickSettings settings) {
        Objects.requireNonNull(settings, "settings");
        if (!enabled || !settings.hasAutomaticWork()) {
            return false;
        }
        if (lastTick == NEVER) {
            return true;
        }
        final long elapsed = gameTime - lastTick;
        return elapsed < 0L || elapsed >= settings.intervalTicks();
    }

    /**
     * Game time of the next automatic pass, or {@link #NEVER} when automatic
     * ticking is disabled.
     */
    public static long nextTickTime(long lastTick, RegionTickSettings settings) {
        Objects.requireNonNull(settings, "settings");
        if (!settings.hasAutomaticWork()) {
            return NEVER;
        }
        if (lastTick == NEVER) {
            return 0L;
        }
        return lastTick + settings.intervalTicks();
    }
}
