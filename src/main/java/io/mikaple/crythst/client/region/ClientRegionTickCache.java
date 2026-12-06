package io.mikaple.crythst.client.region;

import io.mikaple.crythst.network.region.RegionTickState;
import io.mikaple.crythst.network.region.RegionTickStatePayload;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.Level;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Client-side cache of region tick states, keyed by dimension + region name.
 *
 * <p>All mutating methods must run on the client thread. Lookups are cheap
 * enough for per-entity render calls: the cache stores a small linked map and
 * scans matching regions linearly. The cache never touches authoritative world
 * state; it only answers "is this position frozen?" and "what animation time
 * should this region use?".</p>
 *
 * <p>Prediction is intentionally state-only. The server remains authoritative
 * for ticks; this cache merely decides how fast an entity or block entity
 * <em>looks</em> between state packets.</p>
 */
public final class ClientRegionTickCache {
    /** Process-wide cache used by client mixins and render hooks. */
    public static final ClientRegionTickCache INSTANCE = new ClientRegionTickCache();

    private static final double RATE_SCALE_EPSILON = 1.0e-6;
    private static final float VANILLA_RATE = 20.0F;

    private final Map<RegionKey, Entry> entries = new LinkedHashMap<>();
    private Identifier activeDimension;
    private long lastSequence = Long.MIN_VALUE;
    private long lastServerGameTime = Long.MIN_VALUE;
    private long revision;
    private long appliedPayloads;
    private long stalePayloads;
    private long timeRegressions;

    public ClientRegionTickCache() {
    }

    /**
     * Applies one server payload.
     *
     * @param clientGameTime    current client level game time in ticks
     * @param clientDimension   dimension the client is currently displaying;
     *                          packets for another dimension are stale
     * @return {@code false} for stale/out-of-order or wrong-dimension payloads
     */
    public synchronized boolean apply(RegionTickStatePayload payload,
                                      long clientGameTime,
                                      Identifier clientDimension) {
        if (payload == null) {
            return false;
        }
        if (clientDimension != null && !clientDimension.equals(payload.dimension())) {
            stalePayloads++;
            return false;
        }
        if (payload.sequence() <= lastSequence) {
            stalePayloads++;
            return false;
        }

        if (activeDimension != null && !activeDimension.equals(payload.dimension())) {
            entries.clear();
        }
        activeDimension = payload.dimension();
        lastSequence = payload.sequence();
        if (payload.serverGameTime() < lastServerGameTime) {
            // A newer sequence with older level time (world reload or a server
            // clock reset): accept the state but snap the anchors to it.
            timeRegressions++;
        }
        lastServerGameTime = payload.serverGameTime();

        if (payload.fullSnapshot()) {
            final Set<String> incoming = new HashSet<>();
            for (RegionTickState state : payload.regions()) {
                incoming.add(state.name());
            }
            entries.keySet().removeIf(key ->
                    key.dimension().equals(payload.dimension()) && !incoming.contains(key.name()));
        }

        for (RegionTickState state : payload.regions()) {
            final RegionKey key = new RegionKey(payload.dimension(), state.name());
            entries.put(key, new Entry(
                    key,
                    state,
                    clientGameTime,
                    state.animationTicks(),
                    state.sprintTicks(),
                    state.stepTicks()));
        }

        revision++;
        appliedPayloads++;
        return true;
    }

    /** Drops all state. Called on disconnect and on dimension change. */
    public synchronized void clear() {
        entries.clear();
        activeDimension = null;
        lastSequence = Long.MIN_VALUE;
        lastServerGameTime = Long.MIN_VALUE;
        revision++;
    }

    /** The dimension the current cache belongs to, or {@code null}. */
    public synchronized Identifier activeDimension() {
        return activeDimension;
    }

    /** Last accepted payload sequence. */
    public synchronized long lastSequence() {
        return lastSequence;
    }

    /** Monotonic cache revision, useful for debug overlays. */
    public synchronized long revision() {
        return revision;
    }

    /** Number of cached regions. */
    public synchronized int size() {
        return entries.size();
    }

    /**
     * Returns a snapshot of every cached region state.
     *
     * <p>The cache is always scoped to {@link #activeDimension()} (it is cleared
     * when the server switches dimensions), so no extra dimension filter is
     * applied. The returned list is immutable and safe to keep after the cache
     * lock is released; the states themselves are immutable records.</p>
     */
    public synchronized List<RegionTickState> snapshot() {
        final List<RegionTickState> states = new ArrayList<>(entries.size());
        for (Entry entry : entries.values()) {
            states.add(entry.state);
        }
        return List.copyOf(states);
    }

    /** Whether any cached region has sub-tick micro timing enabled. */
    public synchronized boolean hasMicroRegions() {
        for (Entry entry : entries.values()) {
            if (entry.state.microEnabled()) {
                return true;
            }
        }
        return false;
    }

    /** Returns the authoritative state for a named region, if present. */
    public synchronized Optional<RegionTickState> get(Identifier dimension, String name) {
        return Optional.ofNullable(entries.get(new RegionKey(dimension, name)))
                .map(entry -> entry.state);
    }

    /** Finds the region that applies to a position, if any. */
    public synchronized Optional<RegionTickState> regionAt(Identifier dimension,
                                                           double x, double y, double z) {
        final Entry entry = find(dimension, x, y, z);
        return entry == null ? Optional.empty() : Optional.of(entry.state);
    }

    /** Whether any enabled frozen region covers the position. */
    public synchronized boolean isFrozenAt(Identifier dimension,
                                           double x, double y, double z) {
        if (dimension == null) {
            return false;
        }
        for (Entry entry : entries.values()) {
            if (entry.key.dimension().equals(dimension)
                    && entry.state.enabled()
                    && entry.state.frozen()
                    && entry.state.contains(floor(x), floor(y), floor(z))) {
                return true;
            }
        }
        return false;
    }

    /** Convenience overload for runtime hooks. */
    public boolean isFrozenAt(Level level, double x, double y, double z) {
        return level != null && isFrozenAt(level.dimension().identifier(), x, y, z);
    }

    /** Whether any cached region currently requests the glass-block overlay. */
    public synchronized boolean hasVisualizedRegions() {
        for (Entry entry : entries.values()) {
            if (entry.state.enabled() && entry.state.visualize()) {
                return true;
            }
        }
        return false;
    }

    /** Whether a position is inside an enabled region that requests the overlay. */
    public synchronized boolean isVisualizedAt(Identifier dimension,
                                               double x, double y, double z) {
        if (dimension == null) {
            return false;
        }
        final int blockX = floor(x);
        final int blockY = floor(y);
        final int blockZ = floor(z);
        for (Entry entry : entries.values()) {
            if (entry.key.dimension().equals(dimension)
                    && entry.state.enabled()
                    && entry.state.visualize()
                    && entry.state.contains(blockX, blockY, blockZ)) {
                return true;
            }
        }
        return false;
    }

    /** Runtime overload for the visualization query. */
    public boolean isVisualizedAt(Level level, double x, double y, double z) {
        return level != null
                && isVisualizedAt(level.dimension().identifier(), x, y, z);
    }

    /**
     * Predicted animation ticks at a position, or {@link Double#NaN} when no
     * region applies or the region is an identity (vanilla-speed, unfrozen)
     * region.
     */
    public synchronized double animationTicksAt(Identifier dimension,
                                                long clientGameTime,
                                                double x, double y, double z,
                                                float partialTick) {
        final Entry entry = find(dimension, x, y, z);
        if (entry == null || isIdentity(entry.state)) {
            return Double.NaN;
        }
        return entry.animationTicks(clientGameTime, partialTick);
    }

    /** Runtime overload using the level's dimension and game time. */
    public double animationTicksAt(Level level, double x, double y, double z,
                                   float partialTick) {
        if (level == null) {
            return Double.NaN;
        }
        return animationTicksAt(level.dimension().identifier(), level.getGameTime(),
                x, y, z, partialTick);
    }

    /**
     * Predicted animation scale per client tick at a position, or
     * {@link Double#NaN} on the identity path.
     */
    public synchronized double animationScaleAt(Identifier dimension,
                                                long clientGameTime,
                                                double x, double y, double z) {
        final Entry entry = find(dimension, x, y, z);
        if (entry == null || isIdentity(entry.state)) {
            return Double.NaN;
        }
        return entry.animationScale(clientGameTime);
    }

    /** Runtime overload for the animation-scale query. */
    public double animationScaleAt(Level level, double x, double y, double z) {
        if (level == null) {
            return Double.NaN;
        }
        return animationScaleAt(level.dimension().identifier(), level.getGameTime(), x, y, z);
    }

    /**
     * Whether a client tick should run for a position at this client game
     * time. Frozen regions return false unless a step is due; slowed regions
     * return true only on the accumulated animation-tick boundary. Regions with
     * no override return true, preserving vanilla behavior.
     */
    public synchronized boolean shouldTickAt(Level level, double x, double y, double z,
                                             long clientGameTime) {
        if (level == null) {
            return true;
        }
        final Entry entry = find(level.dimension().identifier(), x, y, z);
        if (entry == null || isIdentity(entry.state)) {
            return true;
        }
        final double now = entry.animationTicks(clientGameTime, 0.0F);
        final double previous = entry.animationTicks(clientGameTime - 1L, 0.0F);
        return Math.floor(now + 1.0e-9) > Math.floor(previous + 1.0e-9);
    }

    /** Returns an immutable clock view, or {@code null} on the identity path. */
    public synchronized ClientRegionAnimationClock clockAt(Identifier dimension,
                                                           double x, double y, double z) {
        final Entry entry = find(dimension, x, y, z);
        if (entry == null || isIdentity(entry.state)) {
            return null;
        }
        return new ClientRegionAnimationClock(entry.state, entry.anchorAnimationTicks,
                entry.anchorClientGameTime, entry.remainingSprintTicks,
                entry.remainingStepTicks);
    }

    /** Diagnostic text for debug overlays/commands. */
    public synchronized String statusText() {
        return "regions=" + entries.size()
                + " dimension=" + (activeDimension == null ? "none" : activeDimension)
                + " lastSequence=" + lastSequence
                + " revision=" + revision
                + " applied=" + appliedPayloads
                + " stale=" + stalePayloads
                + " timeRegressions=" + timeRegressions;
    }

    private Entry find(Identifier dimension, double x, double y, double z) {
        if (dimension == null) {
            return null;
        }
        final int blockX = floor(x);
        final int blockY = floor(y);
        final int blockZ = floor(z);
        Entry best = null;
        Entry frozen = null;
        for (Entry entry : entries.values()) {
            if (!entry.key.dimension().equals(dimension)
                    || !entry.state.enabled()
                    || !entry.state.contains(blockX, blockY, blockZ)) {
                continue;
            }
            if (entry.state.frozen()) {
                if (frozen == null || entry.key.name().compareTo(frozen.key.name()) < 0) {
                    frozen = entry;
                }
            } else if (best == null || entry.key.name().compareTo(best.key.name()) < 0) {
                best = entry;
            }
        }
        return frozen != null ? frozen : best;
    }

    /** Identity means vanilla animation is already correct. */
    static boolean isIdentity(RegionTickState state) {
        if (!state.enabled()) {
            return true;
        }
        if (state.frozen() || state.sprintTicks() > 0 || state.stepTicks() > 0) {
            return false;
        }
        return Math.abs(state.rate() - VANILLA_RATE) <= RATE_SCALE_EPSILON;
    }

    /** Shared deterministic prediction formula. */
    static double predict(RegionTickState state, double anchorAnimationTicks,
                          long anchorClientGameTime, long clientGameTime,
                          float partialTick, int remainingSprintTicks,
                          int remainingStepTicks) {
        if (!state.enabled()) {
            return anchorAnimationTicks;
        }
        final double elapsed = elapsed(anchorClientGameTime, clientGameTime, partialTick);
        final double rateScale = rateScale(state.rate());
        if (state.frozen()) {
            if (remainingSprintTicks > 0) {
                return anchorAnimationTicks + Math.min(elapsed, remainingSprintTicks);
            }
            if (remainingStepTicks > 0) {
                return anchorAnimationTicks + Math.min(elapsed, remainingStepTicks);
            }
            return anchorAnimationTicks;
        }
        if (remainingSprintTicks > 0) {
            final double sprinted = Math.min(elapsed, remainingSprintTicks);
            final double rest = Math.max(0.0, elapsed - remainingSprintTicks);
            return anchorAnimationTicks + sprinted + rest * rateScale;
        }
        return anchorAnimationTicks + elapsed * rateScale;
    }

    /** Animation ticks per client tick at a current time. */
    static double scale(RegionTickState state, long anchorClientGameTime,
                        long clientGameTime, int remainingSprintTicks,
                        int remainingStepTicks) {
        if (!state.enabled()) {
            return Double.NaN;
        }
        final double elapsed = Math.max(0L, clientGameTime - anchorClientGameTime);
        if (state.frozen()) {
            if (remainingSprintTicks > 0) {
                return elapsed < remainingSprintTicks ? 1.0 : 0.0;
            }
            if (remainingStepTicks > 0) {
                return elapsed < remainingStepTicks ? 1.0 : 0.0;
            }
            return 0.0;
        }
        if (remainingSprintTicks > 0 && elapsed < remainingSprintTicks) {
            return 1.0;
        }
        return rateScale(state.rate());
    }

    /** Remaining predicted counter after elapsed whole client ticks. */
    static int remaining(int initial, long elapsedTicks) {
        if (initial <= 0) {
            return 0;
        }
        final long whole = Math.max(0L, elapsedTicks);
        if (whole >= initial) {
            return 0;
        }
        return (int) (initial - whole);
    }

    private static double elapsed(long anchorClientGameTime, long clientGameTime,
                                  float partialTick) {
        return Math.max(0.0, (clientGameTime - anchorClientGameTime)
                + (double) Math.max(0.0F, partialTick));
    }

    private static double rateScale(float rate) {
        if (!Float.isFinite(rate) || rate <= 0.0F) {
            return 0.0;
        }
        return Math.min(rate, 10_000.0F) / VANILLA_RATE;
    }

    private static int floor(double value) {
        if (value <= Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        if (value >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.floor(value);
    }

    private record RegionKey(Identifier dimension, String name) {
    }

    private static final class Entry {
        private final RegionKey key;
        private final RegionTickState state;
        private final long anchorClientGameTime;
        private final double anchorAnimationTicks;
        private final int remainingSprintTicks;
        private final int remainingStepTicks;

        private Entry(RegionKey key, RegionTickState state, long anchorClientGameTime,
                      double anchorAnimationTicks,
                      int remainingSprintTicks, int remainingStepTicks) {
            this.key = key;
            this.state = state;
            this.anchorClientGameTime = anchorClientGameTime;
            this.anchorAnimationTicks = anchorAnimationTicks;
            this.remainingSprintTicks = remainingSprintTicks;
            this.remainingStepTicks = remainingStepTicks;
        }

        private double animationTicks(long clientGameTime, float partialTick) {
            return predict(state, anchorAnimationTicks, anchorClientGameTime,
                    clientGameTime, partialTick, remainingSprintTicks, remainingStepTicks);
        }

        private double animationScale(long clientGameTime) {
            return scale(state, anchorClientGameTime, clientGameTime,
                    remainingSprintTicks, remainingStepTicks);
        }
    }
}
