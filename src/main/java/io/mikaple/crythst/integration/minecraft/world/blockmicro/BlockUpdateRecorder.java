package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.RegionTickControl;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.ServerTickRateManager;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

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
    private static final ThreadLocal<ServerLevel> BLOCK_ENTITY_LEVEL = new ThreadLocal<>();
    private static final Map<LevelTicks<?>, ServerLevel> TICK_LEVELS = new IdentityHashMap<>();

    private BlockUpdateRecorder() {
    }

    /** Idempotent lifecycle registration. Call after {@code RegionTickService}. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerTickEvents.START_LEVEL_TICK.register(BlockUpdateRecorder::beginTick);
        ServerTickEvents.END_LEVEL_TICK.register(BlockUpdateRecorder::endTick);
        ServerLevelEvents.LOAD.register((server, level) -> registerLevel(level));
        ServerLevelEvents.UNLOAD.register((server, level) -> clear(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAll());
        BlockMicroMarkerService.register();
        Crythst.LOGGER.info("Crythst block micro-timing recorder registered");
    }

    /** Starts a fresh recording session for one region and freezes that region. */
    public static void begin(ServerLevel level, WorldRegion region) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(region, "region");
        registerLevel(level);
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
        unregisterLevel(level);
        BlockMicroMarkerService.clear(level);
    }

    /**
     * Maps a level's block/fluid tick queues back to the level.
     *
     * <p>{@code LevelTicks#schedule} has no back-reference to its level, so the
     * pending-tick mixin needs this lookup. Registration is idempotent and
     * cheap, and also happens on level load and at the start of every tick.</p>
     */
    public static void registerLevel(ServerLevel level) {
        if (level == null) {
            return;
        }
        TICK_LEVELS.put(level.getBlockTicks(), level);
        TICK_LEVELS.put(level.getFluidTicks(), level);
    }

    /** The level owning a tick queue, or {@code null} when unknown. */
    public static ServerLevel levelFor(LevelTicks<?> ticks) {
        return ticks == null ? null : TICK_LEVELS.get(ticks);
    }

    private static void unregisterLevel(ServerLevel level) {
        TICK_LEVELS.entrySet().removeIf(entry -> entry.getValue() == level);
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
        record(level, kind, pos, source, subject, kind.phaseId(), 0, "");
    }

    /** Records one observed update with explicit phase/depth/detail metadata. */
    public static void record(Level level, BlockUpdateKind kind, BlockPos pos,
                              BlockPos source, Object subject, String phase,
                              int depth, String detail) {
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
        if (state.timeline.record(kind, pos, source, subject, phase, depth, detail)) {
            state.stored++;
        }
    }

    /** Records one scheduled block/fluid tick execution. */
    public static void recordScheduled(ServerLevel level, BlockUpdateKind kind,
                                       BlockPos pos, Object subject) {
        record(level, kind, pos, null, subject);
    }

    /** Records a scheduled tick entering the pending queue. */
    public static void recordScheduledEnqueue(ServerLevel level, ScheduledTick<?> tick) {
        if (level == null || tick == null) {
            return;
        }
        record(level, BlockUpdateKind.ADD_SCHEDULED_TICK, tick.pos(), null, tick.type(),
                "scheduled", 0, "trigger=" + tick.triggerTick()
                        + " priority=" + tick.priority()
                        + " sub=" + tick.subTickOrder());
    }

    /** Records one non-player entity tick. */
    public static void recordEntityTick(ServerLevel level, Entity entity) {
        if (level == null || entity == null) {
            return;
        }
        final EntityType<?> type = entity.getType();
        final String typeId = BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        record(level, BlockUpdateKind.ENTITY_TICK, entity.blockPosition(), null, type,
                "entity", 0, "type=" + typeId + " id=" + entity.getStringUUID());
    }

    /** Marks the level whose {@code tickBlockEntities} loop is running. */
    public static void enterBlockEntityTicks(ServerLevel level) {
        BLOCK_ENTITY_LEVEL.set(level);
    }

    /** Clears the block-entity level marker. */
    public static void exitBlockEntityTicks() {
        BLOCK_ENTITY_LEVEL.remove();
    }

    /** Records one block-entity ticker tick inside the current level loop. */
    public static void recordBlockEntityTick(BlockPos pos, String type) {
        final ServerLevel level = BLOCK_ENTITY_LEVEL.get();
        if (level == null || pos == null || type == null) {
            return;
        }
        record(level, BlockUpdateKind.BLOCK_ENTITY_TICK, pos, null, type,
                "block_entity", 0, "type=" + type);
    }

    /** Records one block event dispatch. */
    public static void recordBlockEvent(ServerLevel level, BlockPos pos, Block block,
                                        int id, int param) {
        record(level, BlockUpdateKind.BLOCK_EVENT, pos, null, block,
                "block_event", 0, "id=" + id + " param=" + param);
    }

    /** Records one direct block-state change. */
    public static void recordSetBlock(ServerLevel level, BlockPos pos,
                                      BlockState state, int flags) {
        if (state == null) {
            return;
        }
        record(level, BlockUpdateKind.SET_BLOCK, pos, null, state.getBlock(),
                "action", 0, "flags=" + flags + " state=" + state);
    }

    /** Records one game event posted to the level dispatcher. */
    public static void recordGameEvent(ServerLevel level, Holder<GameEvent> event, Vec3 pos) {
        if (level == null || event == null || pos == null) {
            return;
        }
        final GameEvent value = event.value();
        final var key = BuiltInRegistries.GAME_EVENT.getKey(value);
        record(level, BlockUpdateKind.GAME_EVENT, BlockPos.containing(pos), null, value,
                "game_event", 0, "id=" + (key == null ? "unknown" : key.toString()));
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
        registerLevel(level);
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
