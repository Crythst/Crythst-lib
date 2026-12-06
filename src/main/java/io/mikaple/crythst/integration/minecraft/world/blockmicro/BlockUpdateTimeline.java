package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import io.mikaple.crythst.api.world.RegionBounds;
import net.minecraft.core.BlockPos;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.NavigableMap;
import java.util.Objects;
import java.util.Set;
import java.util.TreeMap;

/**
 * Bounded, append-only history of per-tick block updates for one region.
 *
 * <p>The timeline is a passive observation structure. It groups events by level
 * game time and keeps each tick's vanilla execution order. Empty ticks are not
 * stored, so stepping naturally skips ticks that produced no updates.</p>
 */
public final class BlockUpdateTimeline {
    /** Default cap on events recorded for one tick. */
    public static final int DEFAULT_MAX_EVENTS_PER_TICK = 8192;
    /** Default cap on retained ticks. */
    public static final int DEFAULT_MAX_TICKS = 512;

    private final RegionBounds bounds;
    private final int maxEventsPerTick;
    private final int maxTicks;
    private final NavigableMap<Long, List<BlockUpdateEvent>> ticks = new TreeMap<>();
    private final Set<Long> truncatedTicks = new HashSet<>();

    private Long openTick;
    private List<BlockUpdateEvent> openEvents;
    private int sequence;

    public BlockUpdateTimeline(RegionBounds bounds) {
        this(bounds, DEFAULT_MAX_EVENTS_PER_TICK, DEFAULT_MAX_TICKS);
    }

    public BlockUpdateTimeline(RegionBounds bounds, int maxEventsPerTick, int maxTicks) {
        this.bounds = Objects.requireNonNull(bounds, "bounds");
        if (maxEventsPerTick < 1) {
            throw new IllegalArgumentException("maxEventsPerTick must be at least 1");
        }
        if (maxTicks < 1) {
            throw new IllegalArgumentException("maxTicks must be at least 1");
        }
        this.maxEventsPerTick = maxEventsPerTick;
        this.maxTicks = maxTicks;
    }

    public RegionBounds bounds() {
        return bounds;
    }

    /** Opens a tick; a tick with the same game time stays open and appends. */
    public void beginTick(long gameTime) {
        if (openTick != null && openTick == gameTime) {
            // Pre-tick updates (for example while the server is frozen) and the
            // level tick itself share the same game time. Keep one continuous
            // ordered list instead of finalising the pre-tick part.
            return;
        }
        if (openTick != null) {
            endTick();
        }
        openTick = gameTime;
        openEvents = new ArrayList<>();
        sequence = 0;
    }

    /**
     * Records one update if it is inside the region and the current tick has
     * budget left.
     *
     * @return whether the event was stored
     */
    public boolean record(BlockUpdateKind kind, BlockPos pos, BlockPos source, Object subject) {
        return record(kind, pos, source, subject, kind.phaseId(), 0, "");
    }

    /**
     * Records one update with explicit phase/depth/detail metadata.
     *
     * @return whether the event was stored
     */
    public boolean record(BlockUpdateKind kind, BlockPos pos, BlockPos source,
                          Object subject, String phase, int depth, String detail) {
        if (openTick == null || pos == null || !bounds.contains(pos)) {
            return false;
        }
        if (openEvents.size() >= maxEventsPerTick) {
            truncatedTicks.add(openTick);
            return false;
        }
        openEvents.add(new BlockUpdateEvent(openTick, sequence++, kind, pos, source, subject,
                phase, depth, detail));
        return true;
    }

    /** Finalises the open tick, merging events recorded after an earlier close. */
    public void endTick() {
        if (openTick == null) {
            return;
        }
        if (!openEvents.isEmpty()) {
            final List<BlockUpdateEvent> existing = ticks.get(openTick);
            if (existing == null) {
                ticks.put(openTick, openEvents);
            } else {
                final int base = existing.size();
                for (int i = 0; i < openEvents.size(); i++) {
                    final BlockUpdateEvent event = openEvents.get(i);
                    existing.add(new BlockUpdateEvent(openTick, base + i, event.kind(),
                            event.pos(), event.source(), event.subject(),
                            event.phase(), event.depth(), event.detail()));
                }
            }
        }
        openTick = null;
        openEvents = null;
        sequence = 0;
        while (ticks.size() > maxTicks) {
            final Long evicted = ticks.pollFirstEntry().getKey();
            truncatedTicks.remove(evicted);
        }
    }

    /** Number of recorded events in a specific tick. */
    public int eventCount(long tick) {
        final List<BlockUpdateEvent> events = eventsOrNull(tick);
        return events == null ? 0 : events.size();
    }

    /** Event at an index, or {@code null} when out of range. */
    public BlockUpdateEvent event(long tick, int index) {
        final List<BlockUpdateEvent> events = eventsOrNull(tick);
        if (events == null || index < 0 || index >= events.size()) {
            return null;
        }
        return events.get(index);
    }

    /** Immutable snapshot of one tick's events. */
    public List<BlockUpdateEvent> events(long tick) {
        final List<BlockUpdateEvent> events = eventsOrNull(tick);
        return events == null ? List.of() : List.copyOf(events);
    }

    /** First retained tick with events, or {@code null}. */
    public Long firstTick() {
        if (!ticks.isEmpty()) {
            return ticks.firstKey();
        }
        return openTick != null && openEvents != null && !openEvents.isEmpty()
                ? openTick : null;
    }

    /** First retained tick strictly after {@code tick}, or {@code null}. */
    public Long nextTick(long tick) {
        if (tick == Long.MAX_VALUE) {
            return null;
        }
        final Long next = ticks.ceilingKey(tick + 1L);
        if (openTick != null && openTick > tick
                && (next == null || openTick < next)
                && !openEvents.isEmpty()) {
            return openTick;
        }
        return next;
    }

    /** Last finalised tick with events, or {@code null}. */
    public Long lastTick() {
        if (openTick != null && openEvents != null && !openEvents.isEmpty()) {
            return openTick;
        }
        return ticks.isEmpty() ? null : ticks.lastKey();
    }

    /** Number of retained ticks with events. */
    public int tickCount() {
        return ticks.size();
    }

    /** Total retained events, including the open tick. */
    public int totalEvents() {
        int total = openEvents == null ? 0 : openEvents.size();
        for (List<BlockUpdateEvent> events : ticks.values()) {
            total += events.size();
        }
        return total;
    }

    /** Whether the tick hit the per-tick cap and stopped recording. */
    public boolean wasTruncated(long tick) {
        return truncatedTicks.contains(tick);
    }

    /** Number of ticks that were truncated at least once. */
    public int truncatedTickCount() {
        return truncatedTicks.size();
    }

    /** Game time of the currently open tick, or {@code null}. */
    public Long openTick() {
        return openTick;
    }

    private List<BlockUpdateEvent> eventsOrNull(long tick) {
        if (openTick != null && openTick == tick) {
            return openEvents;
        }
        return ticks.get(tick);
    }
}
