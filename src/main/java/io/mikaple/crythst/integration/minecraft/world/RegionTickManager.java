package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.subtick.PendingNeighborUpdate;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvent;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickMarkerService;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickSession;
import io.mikaple.crythst.mixin.LevelBlockEntityTickerAccessor;
import io.mikaple.crythst.mixin.LevelTicksAccessor;
import io.mikaple.crythst.mixin.world.ServerLevelTickInvoker;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Predicate;

/**
 * Owns region tick controls and executes controlled region ticks.
 *
 * <p>One manager is instantiated per {@link WorldRuntime}. Automatic region
 * rate/sprint handling still piggybacks on the server level tick, while frozen
 * regions never advance through vanilla; explicit stepping is executed
 * immediately and synchronously by this manager under a forced-tick guard. A
 * live subtick session observes the actual execution of that step and keeps
 * only the current live event snapshot (there is no recorded history and no
 * replay cursor).</p>
 */
public final class RegionTickManager {
    private final WorldRuntime runtime;
    private final Map<String, RegionTickControl> controls = new HashMap<>();
    private final Map<String, SubtickSession> subtickSessions = new LinkedHashMap<>();
    private final Map<String, RegionUpdateStepper> steppers = new LinkedHashMap<>();
    private final Map<String, RegionVirtualClock> virtualClocks = new HashMap<>();
    private RegionUpdateStepper activeStepper;

    public RegionTickManager(WorldRuntime runtime) {
        this.runtime = Objects.requireNonNull(runtime, "runtime");
    }

    public WorldRuntime runtime() {
        return runtime;
    }

    public RegionTickControl control(String name) {
        Objects.requireNonNull(name, "name");
        return controls.computeIfAbsent(name, ignored -> new RegionTickControl());
    }

    public RegionTickControl control(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        return control(region.name());
    }

    public void put(WorldRegion region) {
        control(region.name());
    }

    public void remove(String name) {
        flushPendingUpdates(name);
        controls.remove(name);
        steppers.remove(name);
        final SubtickSession session = subtickSessions.remove(name);
        if (session != null) {
            session.deactivate();
            SubtickMarkerService.clearAll(runtime.level());
        }
        virtualClocks.remove(name);
    }

    private void flushPendingUpdates(String name) {
        final RegionUpdateStepper stepper = steppers.get(name);
        final SubtickSession session = subtickSessions.get(name);
        if (stepper == null || session == null || !session.active()) {
            return;
        }
        try {
            stepper.flushPending(session);
        } catch (RuntimeException error) {
            Crythst.LOGGER.warn("Failed to flush pending subtick updates for {}", name, error);
        }
    }

    public void clear() {
        final boolean hadMarkers = !subtickSessions.isEmpty();
        for (SubtickSession session : subtickSessions.values()) {
            session.deactivate();
        }
        subtickSessions.clear();
        steppers.clear();
        activeStepper = null;
        controls.clear();
        resetVirtualClocks();
        if (hadMarkers) {
            SubtickMarkerService.clearAll(runtime.level());
        }
    }

    /** Whether a block position belongs to an enabled frozen/suspended region. */
    public boolean isFrozenAt(int x, int y, int z) {
        for (WorldRegion region : runtime.regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickControl control = controls.get(region.name());
            if (control != null && (control.frozen() || control.suspendedThisTick())
                    && region.bounds().contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a chunk column belongs to an enabled frozen/suspended region. */
    public boolean isFrozenChunk(int chunkX, int chunkZ) {
        for (WorldRegion region : runtime.regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickControl control = controls.get(region.name());
            if (control != null && (control.frozen() || control.suspendedThisTick())
                    && region.bounds().containsChunk(chunkX, chunkZ)) {
                return true;
            }
        }
        return false;
    }

    /** Start-of-level hook. */
    public void beginLevelTick(ServerLevel level) {
        for (WorldRegion region : runtime.regions()) {
            final RegionTickControl control = control(region.name());
            if (!region.enabled() || !control.frozen()) {
                // A frozen region advances only through explicit controlled
                // ticks; once it resumes normal ticking (or is disabled), drop
                // its virtual clock so the next controlled run re-anchors to
                // the current world time instead of a stale stepped time.
                resetVirtualClock(region.name());
            }
            if (!region.enabled() || control.frozen()) {
                continue;
            }
            control.beginRateTick();
        }
        boolean removedSession = false;
        for (Map.Entry<String, SubtickSession> entry : List.copyOf(subtickSessions.entrySet())) {
            final SubtickSession session = entry.getValue();
            final WorldRegion region = runtime.region(entry.getKey()).orElse(null);
            final RegionTickControl control = region == null ? null : control(region.name());
            if (session == null || !session.active() || region == null || !region.enabled()
                    || control == null || !control.frozen()) {
                // Subtick is strictly a frozen-region facility. Unfreezing a
                // region (by any path) must end the live session instead of
                // recording ordinary entity/block ticks as live subtick events.
                flushPendingUpdates(entry.getKey());
                if (session != null) {
                    session.deactivate();
                }
                subtickSessions.remove(entry.getKey());
                steppers.remove(entry.getKey());
                removedSession = true;
                continue;
            }
            session.bounds(region.bounds());
        }
        if (removedSession) {
            SubtickMarkerService.clearAll(level);
        }
    }

    /** End-of-level hook; also usable directly from tests. */
    public void endLevelTick(ServerLevel level) {
        Objects.requireNonNull(level, "level");
        final int randomTickSpeed = RegionTickService.randomTickSpeed(level);
        for (WorldRegion region : runtime.regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickSettings settings = region.tickSettings();
            final RegionTickControl control = control(region.name());
            final boolean suspended = control.suspendedThisTick();
            control.endRateTick();
            if (suspended || !settings.hasExecutableWork() || control.frozen()) {
                continue;
            }
            if (control.sprintTicks() > 0) {
                control.consumeSprint();
                tickNow(region, randomTickSpeed);
            }
        }
        tickAutoSteps(level);
    }

    private void tickAutoSteps(ServerLevel level) {
        if (subtickSessions.isEmpty()) {
            return;
        }
        final long now = System.nanoTime();
        for (String name : List.copyOf(subtickSessions.keySet())) {
            final SubtickSession session = subtickSessions.get(name);
            if (session == null || !session.active() || !session.autoStepEnabled()
                    || !session.pollAutoStep(now)) {
                continue;
            }
            final WorldRegion region = runtime.region(name).orElse(null);
            if (region == null || !region.enabled() || !control(name).frozen()) {
                continue;
            }
            try {
                final UpdateResult result = stepUpdatesNow(region, 1);
                if (session.autoStopOnBlockChange() && hasBlockChange(result.events())) {
                    session.setAutoStep(false);
                }
            } catch (RuntimeException error) {
                session.setAutoStep(false);
            }
        }
    }

    private static boolean hasBlockChange(List<SubtickEvent> events) {
        for (SubtickEvent event : events) {
            if (event.kind() == SubtickKind.SET_BLOCK) {
                return true;
            }
        }
        return false;
    }

    /**
     * Explicit live subtick step: executes {@code count} complete region ticks
     * synchronously under manager control. No history is created; the active
     * subtick session exposes the events produced by this call.
     */
    public StepResult stepRegionNow(WorldRegion region, int count) {
        Objects.requireNonNull(region, "region");
        if (count < 1) {
            throw new IllegalArgumentException("step count must be at least 1");
        }
        final ServerLevel level = runtime.level();
        if (level.getServer() != null && !level.getServer().isSameThread()) {
            throw new IllegalStateException("region steps must run on the server thread");
        }
        final WorldRegion registered = runtime.region(region.name()).orElseThrow(
                () -> new IllegalArgumentException("region is not registered: " + region.name()));
        final RegionTickControl control = control(registered.name());
        final SubtickSession session = activeSession(registered.name());
        if (session != null) {
            session.bounds(registered.bounds());
            session.beginUpdate(level.getGameTime());
        }

        final long started = System.nanoTime();
        int scheduledBlocks = 0;
        int scheduledFluids = 0;
        int randomChunks = 0;
        int blockEvents = 0;
        int entities = 0;
        int blockEntities = 0;
        int unloaded = 0;
        long cursor = runtime.clock(registered.name()).chunkCursor();
        for (int i = 0; i < count; i++) {
            final long stepTime = nextStepTime(level, registered.name());
            if (session != null) {
                session.gameTime(stepTime);
            }
            final TickCounts ticks = executeControlledTick(level, registered, control,
                    stepTime, cursor);
            scheduledBlocks += ticks.scheduledBlocks();
            scheduledFluids += ticks.scheduledFluids();
            randomChunks += ticks.randomChunks();
            blockEvents += ticks.blockEvents();
            entities += ticks.entities();
            blockEntities += ticks.blockEntities();
            unloaded += ticks.unloaded();
            cursor = ticks.nextCursor();
        }
        runtime.setClock(registered.name(),
                new WorldRuntime.RegionClock(level.getGameTime(), cursor));
        final List<SubtickEvent> events = session == null ? List.of() : session.events();
        final StepResult result = new StepResult(registered.name(), count,
                scheduledBlocks, scheduledFluids, randomChunks, blockEvents,
                entities, blockEntities, unloaded, cursor, events, started);
        if (session != null) {
            session.lastSummary(result.summary());
            SubtickMarkerService.showLatest(level, events);
        }
        return result;
    }

    private TickCounts executeControlledTick(ServerLevel level, WorldRegion region,
                                             RegionTickControl control, long stepTime,
                                             long startCursor) {
        final RegionTickSettings settings = region.tickSettings();
        final RegionBounds bounds = region.bounds();
        final int speed = Math.max(0, RegionTickService.randomTickSpeed(level));
        int scheduledBlocks = 0;
        int scheduledFluids = 0;
        int randomChunks = 0;
        int blockEvents = 0;
        int entities = 0;
        int blockEntities = 0;
        int unloaded = 0;
        long cursor = startCursor;
        final ServerLevelTickInvoker invoker = (ServerLevelTickInvoker) (Object) level;

        try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick();
             RegionTickHooks.Guard controlledTime =
                     RegionTickHooks.controlledGameTime(level, stepTime)) {
            scheduledBlocks = runDueScheduledTicks(level, bounds, stepTime, false);
            scheduledFluids = runDueScheduledTicks(level, bounds, stepTime, true);
            if (settings.randomTicks()) {
                final ChunkPass pass = visitChunks(level, bounds, settings, cursor,
                        chunk -> {
                            level.tickChunk(chunk, speed);
                            return 1;
                        });
                randomChunks = pass.ticked();
                unloaded += pass.unloaded();
                cursor = pass.nextCursor();
            }
            blockEvents = runRegionBlockEvents(level, invoker, bounds);
            entities = tickEntities(level, bounds);
            // Block entities are still part of a tick even when random ticks
            // are disabled. Mark the observation context so ticker hooks can
            // attribute their position to this level.
            SubtickEvents.enterBlockEntityTicks(level);
            try {
                blockEntities = tickBlockEntities(level, bounds);
            } finally {
                SubtickEvents.exitBlockEntityTicks();
            }
        }
        return new TickCounts(scheduledBlocks, scheduledFluids, randomChunks,
                blockEvents, entities, blockEntities, unloaded, cursor);
    }

    static List<ScheduledTick<?>> collectDueScheduledTicks(ServerLevel level,
                                                           RegionBounds bounds,
                                                           long now, boolean fluid) {
        final LevelTicks<?> ticks = fluid ? level.getFluidTicks() : level.getBlockTicks();
        final Long2ObjectMap<LevelChunkTicks<?>> containers =
                ((LevelTicksAccessor) (Object) ticks).crythst$allContainers();
        final List<ScheduledTick<?>> due = new ArrayList<>();
        for (LevelChunkTicks<?> container : containers.values()) {
            container.getAll().forEach(tick -> {
                if (tick.triggerTick() <= now && bounds.contains(tick.pos())) {
                    due.add(tick);
                }
            });
        }
        sortDueScheduledTicks(due);
        return due;
    }

    /**
     * Orders due ticks like vanilla's {@code ScheduledTick.INTRA_TICK_DRAIN_ORDER}:
     * priority first, then sub-tick order. Trigger time decides only whether a
     * tick is due for this tick, not its order among due ticks.
     */
    static void sortDueScheduledTicks(List<ScheduledTick<?>> due) {
        due.sort((left, right) -> {
            final int byPriority = Integer.compare(
                    left.priority().getValue(), right.priority().getValue());
            if (byPriority != 0) {
                return byPriority;
            }
            final int bySubOrder = Long.compare(left.subTickOrder(), right.subTickOrder());
            if (bySubOrder != 0) {
                return bySubOrder;
            }
            return Long.compare(left.triggerTick(), right.triggerTick());
        });
    }

    private static int runDueScheduledTicks(ServerLevel level, RegionBounds bounds,
                                            long now, boolean fluid) {
        final LevelTicks<?> ticks = fluid ? level.getFluidTicks() : level.getBlockTicks();
        final Long2ObjectMap<LevelChunkTicks<?>> containers =
                ((LevelTicksAccessor) (Object) ticks).crythst$allContainers();
        final List<ScheduledTick<?>> due = collectDueScheduledTicks(level, bounds, now, fluid);
        if (due.isEmpty()) {
            return 0;
        }
        final ServerLevelTickInvoker invoker = (ServerLevelTickInvoker) (Object) level;
        int ran = 0;
        for (ScheduledTick<?> tick : due) {
            final LevelChunkTicks<?> container = containers.get(
                    net.minecraft.world.level.ChunkPos.pack(tick.pos()));
            if (container == null) {
                continue;
            }
            removeScheduled(container, tick);
            if (!fluid && tick.type() instanceof Block block) {
                invoker.crythst$tickBlock(tick.pos(), block);
                ran++;
            } else if (fluid && tick.type() instanceof Fluid fluidType) {
                invoker.crythst$tickFluid(tick.pos(), fluidType);
                ran++;
            }
        }
        return ran;
    }

    /**
     * Removes the scheduled tick matching {@code tick}'s type and position.
     * Frozen vanilla ticks are re-queued as fresh {@link ScheduledTick}
     * instances between autostep updates, so identity comparison would leave
     * a duplicate behind and reject newly scheduled ticks for the position.
     */
    static <T> void removeScheduled(LevelChunkTicks<T> container, ScheduledTick<?> tick) {
        container.removeIf(candidate -> candidate.type() == tick.type()
                && candidate.pos().equals(tick.pos()));
    }

    private static int runRegionBlockEvents(ServerLevel level, ServerLevelTickInvoker invoker,
                                            RegionBounds bounds) {
        final ObjectLinkedOpenHashSet<BlockEventData> events = invoker.crythst$blockEvents();
        if (events.isEmpty()) {
            return 0;
        }
        final List<BlockEventData> due = new ArrayList<>();
        for (BlockEventData event : events) {
            if (bounds.contains(event.pos())) {
                due.add(event);
            }
        }
        int handled = 0;
        for (BlockEventData event : due) {
            if (!events.remove(event)) {
                continue;
            }
            if (!level.shouldTickBlocksAt(event.pos())) {
                events.add(event);
                continue;
            }
            if (invoker.crythst$doBlockEvent(event)) {
                handled++;
                broadcastBlockEvent(level, event);
            }
        }
        return handled;
    }

    static void broadcastBlockEvent(ServerLevel level, BlockEventData event) {
        if (level.getServer() == null) {
            return;
        }
        level.getServer().getPlayerList().broadcast(null,
                event.pos().getX(), event.pos().getY(), event.pos().getZ(), 64.0,
                level.dimension(), new net.minecraft.network.protocol.game.ClientboundBlockEventPacket(
                        event.pos(), event.block(), event.paramA(), event.paramB()));
    }

    private static int tickEntities(ServerLevel level, RegionBounds bounds) {
        final List<Entity> due = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity.isRemoved() || entity.isPassenger()
                    || entity instanceof Player || entity instanceof Display) {
                continue;
            }
            if (bounds.contains(entity.blockPosition())) {
                due.add(entity);
            }
        }
        int ticked = 0;
        for (Entity entity : due) {
            if (!entity.isRemoved()) {
                level.tickNonPassenger(entity);
                ticked++;
            }
        }
        return ticked;
    }

    /** Flushes tickers queued while a block-entity tick loop was running. */
    static void flushPendingBlockEntityTickers(ServerLevel level) {
        final LevelBlockEntityTickerAccessor accessor =
                (LevelBlockEntityTickerAccessor) (Object) level;
        final List<TickingBlockEntity> pending = accessor.crythst$pendingBlockEntityTickers();
        if (!pending.isEmpty()) {
            accessor.crythst$blockEntityTickers().addAll(pending);
            pending.clear();
        }
    }

    /**
     * Returns the region's block-entity tickers in the level's global vanilla
     * ticker order. Never iterate a chunk's coordinate-keyed ticker map here:
     * its hash order changes with absolute block positions and breaks vanilla
     * update ordering for machines spanning multiple block entities.
     */
    static List<TickingBlockEntity> blockEntityTickersIn(ServerLevel level,
                                                         RegionBounds bounds) {
        flushPendingBlockEntityTickers(level);
        final LevelBlockEntityTickerAccessor accessor =
                (LevelBlockEntityTickerAccessor) (Object) level;
        return filterBlockEntityTickers(accessor.crythst$blockEntityTickers(), bounds,
                pos -> chunkBlockTicking(level, pos));
    }

    static List<TickingBlockEntity> filterBlockEntityTickers(
            List<TickingBlockEntity> all, RegionBounds bounds,
            Predicate<BlockPos> shouldTick) {
        final List<TickingBlockEntity> due = new ArrayList<>();
        for (TickingBlockEntity ticker : List.copyOf(all)) {
            if (ticker == null || ticker.isRemoved()) {
                continue;
            }
            final BlockPos pos = ticker.getPos();
            if (!bounds.contains(pos) || !shouldTick.test(pos)) {
                continue;
            }
            due.add(ticker);
        }
        return due;
    }

    private static boolean chunkBlockTicking(ServerLevel level, BlockPos pos) {
        final LevelChunk chunk = level.getChunkSource().getChunkNow(
                pos.getX() >> 4, pos.getZ() >> 4);
        return chunk != null && chunk.getFullStatus() != null
                && chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING);
    }

    private static int tickBlockEntities(ServerLevel level, RegionBounds bounds) {
        final List<TickingBlockEntity> due = blockEntityTickersIn(level, bounds);
        if (due.isEmpty()) {
            return 0;
        }
        final LevelBlockEntityTickerAccessor accessor =
                (LevelBlockEntityTickerAccessor) (Object) level;
        final boolean wasTicking = accessor.crythst$tickingBlockEntities();
        accessor.crythst$setTickingBlockEntities(true);
        int ticked = 0;
        try {
            for (TickingBlockEntity ticker : due) {
                if (ticker.isRemoved()) {
                    continue;
                }
                ticker.tick();
                ticked++;
            }
        } finally {
            accessor.crythst$setTickingBlockEntities(wasTicking);
        }
        return ticked;
    }

    private static ChunkPass visitChunks(ServerLevel level, RegionBounds bounds,
                                         RegionTickSettings settings, long startCursor,
                                         ChunkAction action) {
        final long totalChunks = bounds.chunkCount();
        if (totalChunks <= 0L) {
            return new ChunkPass(0, 0, 0L);
        }
        final int budget = (int) Math.min(totalChunks, settings.maxChunksPerTick());
        final long start = Math.floorMod(startCursor, totalChunks);
        final int chunksX = bounds.chunkCountX();
        int ticked = 0;
        int unloaded = 0;
        for (int i = 0; i < budget; i++) {
            final long index = (start + i) % totalChunks;
            final int chunkX = bounds.chunkMinX() + (int) (index % chunksX);
            final int chunkZ = bounds.chunkMinZ() + (int) (index / chunksX);
            final LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                unloaded++;
                continue;
            }
            ticked += action.run(chunk);
        }
        final long nextCursor = (start + budget) % totalChunks;
        return new ChunkPass(ticked, unloaded, nextCursor);
    }

    /** Explicit random-only region pass used by automatic sprint/backend API. */
    public RegionTickService.TickResult tickNow(WorldRegion region, int randomTickSpeed) {
        Objects.requireNonNull(region, "region");
        final ServerLevel level = runtime.level();
        if (level.getServer() != null && !level.getServer().isSameThread()) {
            throw new IllegalStateException("region ticks must run on the server thread");
        }
        final WorldRegion registered = runtime.region(region.name()).orElseThrow(
                () -> new IllegalArgumentException("region is not registered: " + region.name()));
        final long started = System.nanoTime();
        final long now = level.getGameTime();
        final RegionTickSettings settings = registered.tickSettings();
        final RegionBounds bounds = registered.bounds();
        final long totalChunks = bounds.chunkCount();
        final int budget = (int) Math.min(totalChunks, settings.maxChunksPerTick());
        final int speed = Math.max(0, randomTickSpeed);
        final WorldRuntime.RegionClock clock = runtime.clock(registered.name());
        if (!settings.hasExecutableWork() || budget <= 0) {
            runtime.setClock(registered.name(),
                    new WorldRuntime.RegionClock(now, clock.chunkCursor()));
            return new RegionTickService.TickResult(registered.name(), 0, budget, speed,
                    false, 0, "no executable tick kind (randomTicks is disabled)", started);
        }
        final long start = Math.floorMod(clock.chunkCursor(), totalChunks);
        final int chunksX = bounds.chunkCountX();
        int ticked = 0;
        int unloaded = 0;
        for (int i = 0; i < budget; i++) {
            final long index = (start + i) % totalChunks;
            final int chunkX = bounds.chunkMinX() + (int) (index % chunksX);
            final int chunkZ = bounds.chunkMinZ() + (int) (index / chunksX);
            final LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                unloaded++;
                continue;
            }
            if (settings.randomTicks()) {
                try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                    level.tickChunk(chunk, speed);
                }
                ticked++;
            }
        }
        final long nextCursor = (start + budget) % totalChunks;
        runtime.setClock(registered.name(), new WorldRuntime.RegionClock(now, nextCursor));
        final String note = settings.randomTicks()
                ? (unloaded == 0 ? "random chunk ticks" : "random chunk ticks; skipped unloaded chunks")
                : "no executable tick kind (randomTicks is disabled)";
        return new RegionTickService.TickResult(registered.name(), ticked, budget, speed,
                budget < totalChunks, unloaded, note, started);
    }

    /** Enables a live subtick session for a region and freezes it. */
    public SubtickSession startSubtick(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        final WorldRegion registered = runtime.region(region.name()).orElse(region);
        // The live client protocol displays one active region per level; starting
        // another session stops the previous one cleanly.
        for (String name : List.copyOf(subtickSessions.keySet())) {
            if (name.equals(registered.name())) {
                continue;
            }
            flushPendingUpdates(name);
            final SubtickSession old = subtickSessions.remove(name);
            steppers.remove(name);
            if (old != null) {
                old.deactivate();
                if (old.unfreezeOnStop()) {
                    control(name).unfreeze();
                }
            }
        }
        final RegionTickControl control = control(registered.name());
        SubtickSession session = subtickSessions.get(registered.name());
        if (session == null || !session.active()) {
            steppers.remove(registered.name());
            final boolean unfreezeOnStop = !control.frozen();
            control.freeze();
            session = new SubtickSession(registered.name(), registered.bounds(), unfreezeOnStop);
            subtickSessions.put(registered.name(), session);
        } else {
            session.bounds(registered.bounds());
            control.freeze();
        }
        SubtickMarkerService.showLatest(runtime.level(), List.of());
        return session;
    }

    /** Aggregate live revision for server push throttling. */
    public long subtickRevision() {
        long revision = 0L;
        for (SubtickSession session : subtickSessions.values()) {
            if (session.active()) {
                revision += session.revision();
            }
        }
        return revision;
    }

    /** Stops a live subtick session and restores the prior freeze state. */
    public SubtickSession stopSubtick(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        // Flush deferred neighbour/shape updates while the session/stepper are
        // still alive; otherwise updates captured while frozen would be lost
        // when the region resumes normal vanilla ticking.
        flushPendingUpdates(region.name());
        final SubtickSession session = subtickSessions.remove(region.name());
        if (session != null) {
            session.deactivate();
            if (session.unfreezeOnStop()) {
                control(region.name()).unfreeze();
            }
        }
        steppers.remove(region.name());
        SubtickMarkerService.clearAll(runtime.level());
        resetVirtualClock(region.name());
        return session;
    }

    /** Clears live event markers without stopping an active session. */
    public void clearSubtick(WorldRegion region) {
        final SubtickSession session = subtickSessions.get(region.name());
        if (session != null) {
            session.clearEvents();
        }
        SubtickMarkerService.clearAll(runtime.level());
    }

    public SubtickSession activeSession(String regionName) {
        final SubtickSession session = subtickSessions.get(regionName);
        return session != null && session.active() ? session : null;
    }

    public boolean subtickActive(String regionName) {
        return activeSession(regionName) != null;
    }

    public Optional<SubtickSession> subtickSession(String regionName) {
        return Optional.ofNullable(activeSession(regionName));
    }

    public List<WorldRegion> activeSubtickRegions() {
        final List<WorldRegion> regions = new ArrayList<>();
        for (String name : subtickSessions.keySet()) {
            final SubtickSession session = activeSession(name);
            if (session != null) {
                runtime.region(name).ifPresent(regions::add);
            }
        }
        return List.copyOf(regions);
    }

    /**
     * Captures a neighbour/shape update emitted by an executed update or by
     * external block placement inside a frozen live subtick region. Capturing
     * during external placement lets the next {@code subtick step} advance the
     * resulting updates one at a time instead of running them immediately.
     */
    public boolean capturePendingUpdate(ServerLevel level, PendingNeighborUpdate update) {
        if (level != runtime.level() || update == null || subtickSessions.isEmpty()) {
            return false;
        }
        // Top-level controlled updates (scheduled ticks, block events, entity
        // and block-entity ticks) execute vanilla nested updates synchronously
        // so operations like piston moveBlocks keep their exact ordering.
        // Pending external neighbor/shape updates capture their cascades so a
        // portal break or redstone cascade still advances update-by-update.
        final RegionUpdateStepper stepper = activeStepper;
        if (stepper != null) {
            if (stepper.capturing() && stepper.bounds() != null
                    && stepper.bounds().contains(update.pos())) {
                stepper.enqueuePending(update);
                return true;
            }
            return false;
        }
        for (SubtickSession session : subtickSessions.values()) {
            if (!session.active()) {
                continue;
            }
            final RegionTickControl sessionControl = controls.get(session.regionName());
            if (sessionControl == null || !sessionControl.frozen()
                    || !session.bounds().contains(update.pos())) {
                continue;
            }
            final RegionUpdateStepper target = steppers.computeIfAbsent(
                    session.regionName(), name -> new RegionUpdateStepper(
                            this, name, runtime.clock(name).chunkCursor()));
            target.enqueueExternal(update);
            return true;
        }
        return false;
    }

    /** Pending deferred updates waiting for the next subtick step. */
    public int pendingUpdates(String regionName) {
        final RegionUpdateStepper stepper = steppers.get(regionName);
        return stepper == null ? 0 : stepper.pendingCount();
    }

    void enterStepper(RegionUpdateStepper stepper) {
        activeStepper = stepper;
    }

    void exitStepper(RegionUpdateStepper stepper) {
        if (activeStepper == stepper) {
            activeStepper = null;
        }
    }

    /**
     * Steps the active live subtick session update-by-update. Each unit of
     * {@code count} is one concrete update (neighbour, shape, scheduled tick,
     * random tick position, block event, entity or block-entity tick).
     */
    public UpdateResult stepUpdatesNow(WorldRegion region, int count) {
        Objects.requireNonNull(region, "region");
        if (count < 1) {
            throw new IllegalArgumentException("update count must be at least 1");
        }
        final ServerLevel level = runtime.level();
        if (level.getServer() != null && !level.getServer().isSameThread()) {
            throw new IllegalStateException("region updates must run on the server thread");
        }
        final WorldRegion registered = runtime.region(region.name()).orElseThrow(
                () -> new IllegalArgumentException("region is not registered: " + region.name()));
        if (activeSession(registered.name()) == null) {
            throw new IllegalStateException("no active subtick session for " + registered.name());
        }
        final RegionUpdateStepper stepper = steppers.computeIfAbsent(registered.name(),
                name -> new RegionUpdateStepper(this, name,
                        runtime.clock(name).chunkCursor()));
        final UpdateResult result = stepper.stepUpdates(count);
        SubtickMarkerService.showLatest(level, result.events());
        return result;
    }

    /** Called by hooks during actual execution; ignored without an active session. */
    public boolean record(ServerLevel level, SubtickKind kind, BlockPos pos,
                          BlockPos source, Object subject, String phase, int depth,
                          String detail) {
        if (level != runtime.level() || pos == null || subtickSessions.isEmpty()) {
            return false;
        }
        final RegionUpdateStepper stepper = activeStepper;
        for (SubtickSession session : subtickSessions.values()) {
            if (!session.active() || !session.bounds().contains(pos)) {
                continue;
            }
            final RegionTickControl sessionControl = controls.get(session.regionName());
            if (sessionControl == null || !sessionControl.frozen()) {
                // Subtick is strictly a frozen-region facility. Never record
                // ordinary server-tick events (especially entity ticks) for an
                // unfrozen region while a stale session is being torn down.
                continue;
            }
            // Frozen regions only produce live events while an explicit update
            // is executing through this manager; vanilla server ticks that
            // merely defer frozen work must not pollute the live snapshot.
            if (stepper == null || !stepper.executing()
                    || !stepper.regionName().equals(session.regionName())) {
                continue;
            }
            if (session.record(kind, pos, source, subject, phase, depth, detail)) {
                return true;
            }
        }
        return false;
    }

    /** Marks any active subtick snapshot dirty; used for marker refresh. */
    public boolean hasActiveSubtick() {
        for (SubtickSession session : subtickSessions.values()) {
            if (session.active()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Advances a region's virtual controlled-tick clock by exactly one tick.
     * The first controlled tick re-anchors to the current world time; later
     * ticks stay on the controlled timeline even when real server ticks pass
     * between them (for example during autostep).
     */
    long nextStepTime(ServerLevel level, String regionName) {
        final RegionVirtualClock clock = virtualClocks.computeIfAbsent(
                regionName, ignored -> new RegionVirtualClock());
        return clock.next(level.getGameTime());
    }

    /** Drops a region's virtual clock so the next controlled tick re-anchors. */
    void resetVirtualClock(String regionName) {
        virtualClocks.remove(regionName);
    }

    private void resetVirtualClocks() {
        virtualClocks.clear();
    }

    private record TickCounts(int scheduledBlocks, int scheduledFluids, int randomChunks,
                              int blockEvents, int entities, int blockEntities,
                              int unloaded, long nextCursor) {
    }

    private record ChunkPass(int ticked, int unloaded, long nextCursor) {
    }

    @FunctionalInterface
    private interface ChunkAction {
        int run(LevelChunk chunk);
    }

    /**
     * Result of stepping one or more individual live updates.
     */
    public record UpdateResult(String regionName, int updates, int ticksCompleted,
                               long tick, String phase, List<SubtickEvent> events,
                               long startedNanos) {
        public UpdateResult {
            Objects.requireNonNull(regionName, "regionName");
            phase = phase == null ? "" : phase;
            events = List.copyOf(events);
        }

        public double elapsedMillis() {
            return (System.nanoTime() - startedNanos) / 1_000_000.0;
        }

        public String summary() {
            return "region=" + regionName + " updates=" + updates
                    + " ticks=" + ticksCompleted
                    + " tickTime=" + tick
                    + " phase=" + (phase.isBlank() ? "none" : phase)
                    + " events=" + events.size()
                    + String.format(java.util.Locale.ROOT, " %.2fms", elapsedMillis());
        }
    }

    /**
     * Result of one explicit immediate region step.
     */
    public record StepResult(String regionName, int steps, int scheduledBlocks,
                             int scheduledFluids, int randomChunks, int blockEvents,
                             int entities, int blockEntities, int unloadedChunks,
                             long nextCursor, List<SubtickEvent> events, long startedNanos) {
        public StepResult {
            Objects.requireNonNull(regionName, "regionName");
            events = List.copyOf(events);
        }

        public double elapsedMillis() {
            return (System.nanoTime() - startedNanos) / 1_000_000.0;
        }

        /** One-line summary for command feedback. */
        public String summary() {
            return "region=" + regionName + " steps=" + steps
                    + " scheduledBlocks=" + scheduledBlocks
                    + " scheduledFluids=" + scheduledFluids
                    + " randomChunks=" + randomChunks
                    + " blockEvents=" + blockEvents
                    + " entities=" + entities
                    + " blockEntities=" + blockEntities
                    + " unloaded=" + unloadedChunks
                    + " events=" + events.size()
                    + String.format(java.util.Locale.ROOT, " %.2fms", elapsedMillis());
        }
    }
}
