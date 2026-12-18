package io.mikaple.crythst.integration.minecraft.world.subtick;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.RegionTickManager;
import io.mikaple.crythst.integration.minecraft.world.WorldRuntime;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLevelEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Hook bridge and lifecycle helpers for live subtick observation.
 *
 * <p>This class no longer records or stores history. Hook methods forward
 * observed events to the active {@link RegionTickManager} session for the
 * region containing the event; sessions only keep the current live step.</p>
 */
public final class SubtickEvents {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();
    private static final ThreadLocal<ServerLevel> BLOCK_ENTITY_LEVEL = new ThreadLocal<>();
    private static final Map<LevelTicks<?>, ServerLevel> TICK_LEVELS = new IdentityHashMap<>();

    private SubtickEvents() {
    }

    /** Idempotent lifecycle registration. Call after {@code RegionTickService}. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerLevelEvents.LOAD.register((server, level) -> registerLevel(level));
        ServerLevelEvents.UNLOAD.register((server, level) -> unregisterLevel(level));
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> clearAllLevels());
        SubtickMarkerService.register();
        Crythst.LOGGER.info("Crythst live subtick hooks registered");
    }

    /** Remembers a level's block/fluid tick queues for enqueue observation. */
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
        if (level == null) {
            return;
        }
        TICK_LEVELS.entrySet().removeIf(entry -> entry.getValue() == level);
        clearMarkers(level);
    }

    private static void clearAllLevels() {
        TICK_LEVELS.clear();
        BLOCK_ENTITY_LEVEL.remove();
    }

    private static void clearMarkers(ServerLevel level) {
        SubtickMarkerService.clear(level);
    }

    /** Records one observed neighbour/shape update. */
    public static void record(Level level, SubtickKind kind, BlockPos pos,
                              BlockPos source, Object subject) {
        record(level, kind, pos, source, subject, kind.phaseId(), 0, "");
    }

    /** Records one observed update with explicit phase/depth/detail metadata. */
    public static void record(Level level, SubtickKind kind, BlockPos pos,
                              BlockPos source, Object subject, String phase,
                              int depth, String detail) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return;
        }
        final WorldRuntime runtime = WorldRuntime.getIfPresent(serverLevel);
        if (runtime == null) {
            return;
        }
        final RegionTickManager manager = runtime.tickManager();
        manager.record(serverLevel, kind, pos, source, subject, phase, depth,
                clip(detail));
    }

    /** Replaces/discards detail text that would exceed the payload limit. */
    private static String clip(String value) {
        if (value == null) {
            return "";
        }
        return value.length() <= 400 ? value : value.substring(0, 397) + "...";
    }

    /**
     * Captures a neighbour/shape update while a controlled subtick update is
     * executing. Returns true when the update was deferred and the vanilla
     * neighbor-updater call must be cancelled.
     */
    public static boolean capturePendingUpdate(Level level, PendingNeighborUpdate update) {
        if (!(level instanceof ServerLevel serverLevel) || update == null) {
            return false;
        }
        final WorldRuntime runtime = WorldRuntime.getIfPresent(serverLevel);
        if (runtime == null) {
            return false;
        }
        return runtime.tickManager().capturePendingUpdate(serverLevel, update);
    }

    /** Records one scheduled block/fluid tick execution. */
    public static void recordScheduled(ServerLevel level, SubtickKind kind,
                                       BlockPos pos, Object subject) {
        record(level, kind, pos, null, subject, kind.phaseId(), 0, "");
    }

    /** Records one random block/fluid tick action. */
    public static void recordRandomTick(ServerLevel level, BlockPos pos, Object subject,
                                        String detail) {
        record(level, SubtickKind.RANDOM_TICK, pos, null, subject,
                SubtickKind.RANDOM_TICK.phaseId(), 0, detail);
    }

    /** Records a scheduled tick entering the pending queue. */
    public static void recordScheduledEnqueue(ServerLevel level, ScheduledTick<?> tick) {
        if (level == null || tick == null) {
            return;
        }
        record(level, SubtickKind.ADD_SCHEDULED_TICK, tick.pos(), null, tick.type(),
                SubtickKind.ADD_SCHEDULED_TICK.phaseId(), 0, "trigger=" + tick.triggerTick()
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
        record(level, SubtickKind.ENTITY_TICK, entity.blockPosition(), null, type,
                SubtickKind.ENTITY_TICK.phaseId(), 0,
                "type=" + typeId + " id=" + entity.getStringUUID());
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
        record(level, SubtickKind.BLOCK_ENTITY_TICK, pos, null, type,
                SubtickKind.BLOCK_ENTITY_TICK.phaseId(), 0, "type=" + type);
    }

    /** Records one block event dispatch. */
    public static void recordBlockEvent(ServerLevel level, BlockPos pos, Block block,
                                        int id, int param) {
        record(level, SubtickKind.BLOCK_EVENT, pos, null, block,
                SubtickKind.BLOCK_EVENT.phaseId(), 0, "id=" + id + " param=" + param);
    }

    /** Records one successful direct block-state change with old and new state. */
    public static void recordSetBlock(ServerLevel level, BlockPos pos,
                                      BlockState oldState, BlockState state, int flags) {
        if (state == null) {
            return;
        }
        final String before = oldState == null ? "<none>" : oldState.toString();
        record(level, SubtickKind.SET_BLOCK, pos, null, state.getBlock(),
                SubtickKind.SET_BLOCK.phaseId(), 0,
                "flags=" + flags + " old=" + before + " new=" + state);
    }

    /** Records one game event posted to the level dispatcher. */
    public static void recordGameEvent(ServerLevel level, Holder<GameEvent> event, Vec3 pos) {
        if (level == null || event == null || pos == null) {
            return;
        }
        final GameEvent value = event.value();
        final var key = BuiltInRegistries.GAME_EVENT.getKey(value);
        record(level, SubtickKind.GAME_EVENT, BlockPos.containing(pos), null, value,
                SubtickKind.GAME_EVENT.phaseId(), 0,
                "id=" + (key == null ? "unknown" : key.toString()));
    }

    /** Idempotent cleanup for tests/diagnostics. */
    public static void resetLevelTracking() {
        TICK_LEVELS.clear();
        BLOCK_ENTITY_LEVEL.remove();
    }

    /** Immutable list of regions currently active for a level. */
    public static List<WorldRegion> activeRegions(WorldRuntime runtime) {
        return runtime.tickManager().activeSubtickRegions();
    }
}
