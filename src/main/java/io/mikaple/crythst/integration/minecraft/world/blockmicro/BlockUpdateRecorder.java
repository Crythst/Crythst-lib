package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.RegionTickControl;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Passive recorder and single-step cursor for block update micro-timing.
 *
 * <p>The recorder never changes vanilla execution: neighbour, shape and
 * scheduled tick hooks only append an event to the current tick's
 * {@link BlockUpdateTimeline}. Stepping is a replay over that recorded order and
 * spawns glass markers so consecutive updates are visually distinguishable.</p>
 *
 * <p>{@code blockmicro start} freezes the <em>region</em> (not the server) and
 * remembers whether it did so; stopping or clearing restores the previous
 * freeze state. Stepping uses the region step path when the region is frozen,
 * or exactly one vanilla tick when the whole server is frozen.</p>
 */
public final class BlockUpdateRecorder {
    /** Hard cap on rows exposed to the client timeline. */
    public static final int MAX_ROWS = 4096;

    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final Map<ServerLevel, State> LEVELS = new IdentityHashMap<>();

    private BlockUpdateRecorder() {
    }

    /** Idempotent lifecycle registration. Call after {@code RegionTickService}. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerTickEvents.START_LEVEL_TICK.register(BlockUpdateRecorder::beginTick);
        ServerTickEvents.END_LEVEL_TICK.register(BlockUpdateRecorder::endTick);
        ServerLevelEvents.UNLOAD.register((server, level) -> clear(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAll());
        BlockMicroMarkerService.register();
        Crythst.LOGGER.info("Crythst block micro-timing recorder registered");
    }

    /** Starts a fresh recording session for one region and freezes that region. */
    public static void begin(ServerLevel level, WorldRegion region) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(region, "region");
        final State state = LEVELS.computeIfAbsent(level, ignored -> new State());
        restoreFreeze(level, state);
        BlockMicroMarkerService.clear(level);
        state.timeline = new BlockUpdateTimeline(region.bounds());
        state.regionName = region.name();
        state.recording = true;
        state.cursor = -1;
        state.seen = 0L;
        state.stored = 0L;

        final RegionTickControl control = WorldRuntime.get(level).tickControl(region.name());
        state.unfreezeOnStop = !control.frozen();
        if (state.unfreezeOnStop) {
            control.freeze();
        }
        // The command runs inside a tick; begin it now so the rest of this tick
        // is recorded even though START_LEVEL_TICK already passed.
        state.timeline.beginTick(level.getGameTime());
    }

    /** Stops recording but keeps the history available for stepping/query. */
    public static void stop(ServerLevel level) {
        final State state = LEVELS.get(level);
        if (state == null) {
            return;
        }
        if (state.recording && state.timeline != null) {
            state.timeline.endTick();
        }
        state.recording = false;
        restoreFreeze(level, state);
    }

    /** Drops the session, history and visual markers. */
    public static void clear(ServerLevel level) {
        final State state = LEVELS.remove(level);
        if (state != null) {
            restoreFreeze(level, state);
            state.timeline = null;
            state.recording = false;
        }
        BlockMicroMarkerService.clear(level);
    }

    /** Whether a session is actively recording. */
    public static boolean isRecording(ServerLevel level) {
        final State state = LEVELS.get(level);
        return state != null && state.recording && state.timeline != null;
    }

    /** Active session region name, or {@code null}. */
    public static String activeRegion(ServerLevel level) {
        final State state = LEVELS.get(level);
        return state == null ? null : state.regionName;
    }

    /** Flat recorded events in vanilla order, capped at {@link #MAX_ROWS}. */
    public static List<BlockUpdateEvent> flatten(ServerLevel level) {
        final State state = LEVELS.get(level);
        if (state == null || state.timeline == null) {
            return List.of();
        }
        return flatten(state.timeline);
    }

    /** Records one observed neighbour/shape update. */
    public static void record(Level level, BlockUpdateKind kind, BlockPos pos,
                              BlockPos source, Object subject) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        final State state = LEVELS.get(serverLevel);
        if (state == null || !state.recording || state.timeline == null) {
            return;
        }
        state.seen++;
        if (state.timeline.openTick() == null) {
            // Updates can happen between level ticks (commands, player
            // placement, redstone while frozen). Keep them under the current
            // game time instead of dropping them.
            state.timeline.beginTick(serverLevel.getGameTime());
        }
        if (state.timeline.record(kind, pos, source, subject)) {
            state.stored++;
        }
    }

    /** Records one scheduled block/fluid tick execution. */
    public static void recordScheduled(ServerLevel level, BlockUpdateKind kind,
                                       BlockPos pos, Object subject) {
        record(level, kind, pos, null, subject);
    }

    /**
     * Steps the cursor by {@code delta} rows and visualises the new event.
     * Forward movement at the end of the history requests one extra game tick.
     */
    public static StepResult step(ServerLevel level, int delta) {
        final State state = LEVELS.get(level);
        if (state == null || state.timeline == null) {
            return StepResult.notRecording();
        }
        final List<BlockUpdateEvent> events = flatten(state.timeline);
        final int total = events.size();
        if (state.cursor >= total) {
            state.cursor = total - 1;
        }
        if (delta > 0) {
            if (state.cursor >= total - 1) {
                final boolean advanced = advanceTick(level, state);
                return new StepResult(true, null, advanced, true,
                        state.regionName, state.cursor, total);
            }
            state.cursor = Math.min(total - 1, state.cursor + delta);
        } else if (delta < 0) {
            state.cursor = Math.max(-1, state.cursor + delta);
        }
        return result(level, state, events, false);
    }

    /** Moves the cursor to an absolute row. */
    public static StepResult jump(ServerLevel level, int row) {
        final State state = LEVELS.get(level);
        if (state == null || state.timeline == null) {
            return StepResult.notRecording();
        }
        final List<BlockUpdateEvent> events = flatten(state.timeline);
        state.cursor = Math.max(-1, Math.min(events.size() - 1, row));
        return result(level, state, events, false);
    }

    private static StepResult result(ServerLevel level, State state,
                                     List<BlockUpdateEvent> events, boolean advanced) {
        final int total = events.size();
        final BlockUpdateEvent event = state.cursor >= 0 && state.cursor < total
                ? events.get(state.cursor) : null;
        if (event != null) {
            BlockMicroMarkerService.show(level, event);
        }
        return new StepResult(true, event, advanced, state.cursor >= total - 1,
                state.regionName, state.cursor, total);
    }

    /** Immutable diagnostic snapshot. */
    public static Status status(ServerLevel level) {
        final State state = LEVELS.get(level);
        if (state == null || state.timeline == null) {
            return new Status(false, null, false, 0, -1, 0L, 0L,
                    null, null, null, null, 0, false);
        }
        final List<BlockUpdateEvent> events = flatten(state.timeline);
        if (state.cursor >= events.size()) {
            state.cursor = events.size() - 1;
        }
        final BlockUpdateEvent current = state.cursor >= 0 && state.cursor < events.size()
                ? events.get(state.cursor) : null;
        final BlockUpdateEvent next = state.cursor + 1 < events.size()
                ? events.get(state.cursor + 1) : null;
        return new Status(state.recording, state.regionName, true,
                events.size(), state.cursor, state.seen, state.stored,
                current, next, state.timeline.firstTick(), state.timeline.lastTick(),
                state.timeline.truncatedTickCount(), state.unfreezeOnStop);
    }

    private static void beginTick(ServerLevel level) {
        final State state = LEVELS.get(level);
        if (state != null && state.recording && state.timeline != null) {
            state.timeline.beginTick(level.getGameTime());
        }
    }

    private static void endTick(ServerLevel level) {
        final State state = LEVELS.get(level);
        if (state != null && state.recording && state.timeline != null) {
            state.timeline.endTick();
        }
    }

    private static List<BlockUpdateEvent> flatten(BlockUpdateTimeline timeline) {
        final List<BlockUpdateEvent> events = new ArrayList<>();
        Long tick = timeline.firstTick();
        while (tick != null && events.size() < MAX_ROWS) {
            final int count = timeline.eventCount(tick);
            for (int i = 0; i < count && events.size() < MAX_ROWS; i++) {
                final BlockUpdateEvent event = timeline.event(tick, i);
                if (event != null) {
                    events.add(event);
                }
            }
            tick = timeline.nextTick(tick);
        }
        return events;
    }

    private static boolean advanceTick(ServerLevel level, State state) {
        final ServerTickRateManager manager = level.getServer() == null
                ? null : level.getServer().tickRateManager();
        if (manager != null && manager.isFrozen()) {
            return manager.stepGameIfPaused(1);
        }
        if (state.regionName != null) {
            final RegionTickControl control = WorldRuntime.get(level)
                    .tickControl(state.regionName);
            if (control.frozen()) {
                control.step(1);
                return true;
            }
        }
        return false;
    }

    private static void restoreFreeze(ServerLevel level, State state) {
        if (state.unfreezeOnStop && state.regionName != null) {
            WorldRuntime.get(level).tickControl(state.regionName).unfreeze();
        }
        state.unfreezeOnStop = false;
    }

    private static void clearAll() {
        for (ServerLevel level : List.copyOf(LEVELS.keySet())) {
            clear(level);
        }
    }

    private static final class State {
        private BlockUpdateTimeline timeline;
        private String regionName;
        private boolean recording;
        private boolean unfreezeOnStop;
        private int cursor = -1;
        private long seen;
        private long stored;
    }

    /**
     * Result of one step/jump.
     *
     * @param recording     whether a session exists
     * @param event         event at the new cursor, or {@code null}
     * @param advancedTick  whether one extra game tick was requested
     * @param atEnd         whether the cursor is on the last recorded row
     * @param regionName    active region
     * @param cursor        flat row cursor, -1 before the first event
     * @param totalRows     recorded rows visible to the timeline
     */
    public record StepResult(boolean recording, BlockUpdateEvent event,
                             boolean advancedTick, boolean atEnd, String regionName,
                             int cursor, int totalRows) {
        static StepResult notRecording() {
            return new StepResult(false, null, false, true, null, -1, 0);
        }
    }

    /**
     * Diagnostic snapshot used by {@code /regiontick ... blockmicro query}.
     */
    public record Status(boolean recording, String regionName, boolean sessionActive,
                         int totalRows, int cursor, long seen, long stored,
                         BlockUpdateEvent current, BlockUpdateEvent next,
                         Long firstTick, Long lastTick, int truncatedTickCount,
                         boolean autoFrozenRegion) {
    }
}
