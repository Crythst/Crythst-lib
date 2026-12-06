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
 * <p>Stepping requires the server ({@code /tick freeze}) or the region to be
 * frozen. When the recorded history is exhausted, a step requests exactly one
 * more game tick; the next step consumes the first event of that tick.</p>
 */
public final class BlockUpdateRecorder {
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

    /** Starts a fresh recording session for one region. */
    public static void begin(ServerLevel level, WorldRegion region) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(region, "region");
        final State state = LEVELS.computeIfAbsent(level, ignored -> new State());
        BlockMicroMarkerService.clear(level);
        state.timeline = new BlockUpdateTimeline(region.bounds());
        state.regionName = region.name();
        state.recording = true;
        state.cursorTick = Long.MIN_VALUE;
        state.cursorIndex = -1;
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
    }

    /** Drops the session, history and visual markers. */
    public static void clear(ServerLevel level) {
        final State state = LEVELS.remove(level);
        if (state != null) {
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
        state.timeline.record(kind, pos, source, subject);
    }

    /** Records one scheduled block/fluid tick execution. */
    public static void recordScheduled(ServerLevel level, BlockUpdateKind kind,
                                       BlockPos pos, Object subject) {
        record(level, kind, pos, null, subject);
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

    /**
     * Steps up to {@code count} recorded events, visualising each one.
     *
     * <p>When the history is exhausted and the server or region is frozen, one
     * extra game tick is requested. The events of that tick become available on
     * the next step call.</p>
     */
    public static StepResult step(ServerLevel level, int count) {
        final State state = LEVELS.get(level);
        if (state == null || state.timeline == null) {
            return StepResult.notRecording();
        }
        final java.util.List<BlockUpdateEvent> events = new java.util.ArrayList<>();
        for (int i = 0; i < count; i++) {
            final BlockUpdateEvent event = takeNext(state);
            if (event == null) {
                break;
            }
            BlockMicroMarkerService.show(level, event);
            events.add(event);
        }
        boolean advanced = false;
        boolean atEnd = peekNext(state) == null;
        if (events.size() < count && atEnd) {
            advanced = advanceTick(level, state);
            atEnd = peekNext(state) == null;
        }
        return new StepResult(true, List.copyOf(events), advanced, atEnd,
                state.regionName, cursorTick(state), state.cursorIndex);
    }

    /** Immutable diagnostic snapshot. */
    public static Status status(ServerLevel level) {
        final State state = LEVELS.get(level);
        if (state == null || state.timeline == null) {
            return new Status(false, null, false, 0, 0, null, -1,
                    null, null, null, null, 0);
        }
        final Long cursorTick = cursorTick(state);
        final BlockUpdateEvent last = cursorTick == null
                ? null : state.timeline.event(cursorTick, state.cursorIndex);
        return new Status(state.recording, state.regionName, true,
                state.timeline.tickCount(), state.timeline.totalEvents(),
                cursorTick, state.cursorIndex, last, peekNext(state),
                state.timeline.firstTick(), state.timeline.lastTick(),
                state.timeline.truncatedTickCount());
    }

    private static BlockUpdateEvent takeNext(State state) {
        final BlockUpdateTimeline timeline = state.timeline;
        if (timeline == null) {
            return null;
        }
        if (state.cursorTick == Long.MIN_VALUE) {
            final Long first = timeline.firstTick();
            if (first == null) {
                return null;
            }
            state.cursorTick = first;
            state.cursorIndex = 0;
            return timeline.event(first, 0);
        }
        if (state.cursorIndex + 1 < timeline.eventCount(state.cursorTick)) {
            state.cursorIndex++;
            return timeline.event(state.cursorTick, state.cursorIndex);
        }
        final Long next = timeline.nextTick(state.cursorTick);
        if (next == null) {
            return null;
        }
        state.cursorTick = next;
        state.cursorIndex = 0;
        return timeline.event(next, 0);
    }

    private static BlockUpdateEvent peekNext(State state) {
        final BlockUpdateTimeline timeline = state.timeline;
        if (timeline == null) {
            return null;
        }
        if (state.cursorTick == Long.MIN_VALUE) {
            final Long first = timeline.firstTick();
            return first == null ? null : timeline.event(first, 0);
        }
        if (state.cursorIndex + 1 < timeline.eventCount(state.cursorTick)) {
            return timeline.event(state.cursorTick, state.cursorIndex + 1);
        }
        final Long next = timeline.nextTick(state.cursorTick);
        return next == null ? null : timeline.event(next, 0);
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

    private static Long cursorTick(State state) {
        return state.cursorTick == Long.MIN_VALUE ? null : state.cursorTick;
    }

    private static void clearAll() {
        for (ServerLevel level : java.util.List.copyOf(LEVELS.keySet())) {
            clear(level);
        }
    }

    private static final class State {
        private BlockUpdateTimeline timeline;
        private String regionName;
        private boolean recording;
        private long cursorTick = Long.MIN_VALUE;
        private int cursorIndex = -1;
    }

    /**
     * Result of one step command.
     *
     * @param recording     whether a session exists
     * @param events        events consumed by this step, in order
     * @param advancedTick  whether one extra game tick was requested
     * @param atEnd         whether no further recorded event is pending
     * @param regionName    active region
     * @param cursorTick    tick of the last consumed event
     * @param cursorIndex   index of the last consumed event
     */
    public record StepResult(boolean recording, List<BlockUpdateEvent> events,
                             boolean advancedTick, boolean atEnd, String regionName,
                             Long cursorTick, int cursorIndex) {
        public StepResult {
            events = List.copyOf(events);
        }

        /** Number of events consumed. */
        public int stepped() {
            return events.size();
        }

        /** Last consumed event, or {@code null}. */
        public BlockUpdateEvent lastEvent() {
            return events.isEmpty() ? null : events.get(events.size() - 1);
        }

        static StepResult notRecording() {
            return new StepResult(false, List.of(), false, true, null, null, -1);
        }
    }

    /**
     * Diagnostic snapshot used by {@code /regiontick ... blockmicro query}.
     */
    public record Status(boolean recording, String regionName, boolean sessionActive,
                         int tickCount, int totalEvents, Long cursorTick, int cursorIndex,
                         BlockUpdateEvent lastEvent, BlockUpdateEvent nextEvent,
                         Long firstTick, Long lastTick, int truncatedTickCount) {
    }
}
