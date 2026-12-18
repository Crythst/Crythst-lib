package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.integration.minecraft.world.subtick.PendingNeighborUpdate;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickSession;
import io.mikaple.crythst.mixin.LevelChunkTickAccessor;
import io.mikaple.crythst.mixin.LevelTicksAccessor;
import io.mikaple.crythst.mixin.world.ServerLevelTickInvoker;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.objects.ObjectLinkedOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.BlockEventData;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.LevelChunkSection;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import net.minecraft.world.ticks.LevelChunkTicks;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Executes a frozen region tick as individually steppable updates.
 *
 * <p>One call to {@link #stepUpdates} advances a single update: a neighbour or
 * shape update, a scheduled block/fluid tick, one random block/fluid tick
 * position, a block event, an entity tick or a block-entity ticker tick.
 * Neighbour/shape updates triggered by an executed update are captured through
 * vanilla's {@code CollectingNeighborUpdater} entry points and deferred into
 * the cursor's pending stack, preserving vanilla's update ordering while
 * allowing the manager to pause between every update. All phases are explicit
 * and every actual block-state change is recorded live as a {@code set_block}
 * event with its old and new state.</p>
 */
final class RegionUpdateStepper {
    private enum Phase {
        SCHEDULED_BLOCK,
        SCHEDULED_FLUID,
        RANDOM_TICK,
        BLOCK_EVENT,
        ENTITY_TICK,
        BLOCK_ENTITY_TICK,
        DONE;

        Phase next() {
            final Phase[] values = values();
            return this == DONE ? DONE : values[ordinal() + 1];
        }
    }

    private final RegionTickManager manager;
    private final ServerLevel level;
    private final String regionName;
    private RegionBounds bounds;
    private RegionTickSettings settings;
    private long chunkCursor;

    private boolean tickActive;
    private long stepTime;
    private Phase phase = Phase.DONE;
    private boolean phasePrepared;
    private int ticksCompleted;

    private final Deque<ScheduledTick<?>> scheduledBlocks = new ArrayDeque<>();
    private final Deque<ScheduledTick<?>> scheduledFluids = new ArrayDeque<>();
    private final Deque<RandomChunkCursor> randomChunks = new ArrayDeque<>();
    private RandomChunkCursor activeRandomChunk;
    private final Deque<BlockEventData> blockEvents = new ArrayDeque<>();
    private final Deque<Entity> entities = new ArrayDeque<>();
    private final Deque<BlockEntityTask> blockEntities = new ArrayDeque<>();

    private final Deque<PendingNeighborUpdate> rootPending = new ArrayDeque<>();
    private final Deque<PendingNeighborUpdate> pendingStack = new ArrayDeque<>();
    private final List<PendingNeighborUpdate> addedThisLayer = new ArrayList<>();

    private boolean executing;
    private boolean executingPending;

    RegionUpdateStepper(RegionTickManager manager, String regionName, long initialChunkCursor) {
        this.manager = Objects.requireNonNull(manager, "manager");
        this.level = manager.runtime().level();
        this.regionName = Objects.requireNonNull(regionName, "regionName");
        this.chunkCursor = Math.max(0L, initialChunkCursor);
        refreshRegion();
    }

    String regionName() {
        return regionName;
    }

    RegionBounds bounds() {
        return bounds;
    }

    boolean capturing() {
        return executing;
    }

    void enqueuePending(PendingNeighborUpdate update) {
        if (executingPending) {
            addedThisLayer.add(update);
        } else {
            rootPending.addLast(update);
        }
    }

    /** Captures a neighbour/shape update caused by an external action while frozen. */
    void enqueueExternal(PendingNeighborUpdate update) {
        rootPending.addLast(update);
    }

    int pendingCount() {
        return rootPending.size() + pendingStack.size() + addedThisLayer.size();
    }

    /** Discards all pending work for this stepper. */
    void reset() {
        tickActive = false;
        phase = Phase.DONE;
        phasePrepared = false;
        scheduledBlocks.clear();
        scheduledFluids.clear();
        randomChunks.clear();
        activeRandomChunk = null;
        blockEvents.clear();
        entities.clear();
        blockEntities.clear();
        rootPending.clear();
        pendingStack.clear();
        addedThisLayer.clear();
        executing = false;
        executingPending = false;
    }

    private void refreshRegion() {
        final WorldRuntime runtime = manager.runtime();
        final WorldRegion region = runtime.region(regionName).orElse(null);
        if (region == null) {
            bounds = null;
            settings = null;
            return;
        }
        bounds = region.bounds();
        settings = region.tickSettings();
    }

    /**
     * Advances at most {@code count} individual updates and returns the live
     * snapshot of the last executed update.
     */
    RegionTickManager.UpdateResult stepUpdates(int count) {
        Objects.requireNonNull(manager, "manager");
        refreshRegion();
        if (bounds == null || settings == null) {
            throw new IllegalArgumentException("region is not registered: " + regionName);
        }
        final SubtickSession session = manager.activeSession(regionName);
        if (session == null) {
            throw new IllegalStateException("no active subtick session for " + regionName);
        }
        session.bounds(bounds);
        final long started = System.nanoTime();
        int updates = 0;
        String lastPhase = "";
        for (int i = 0; i < count; i++) {
            refreshRegion();
            if (bounds == null || settings == null) {
                break;
            }
            final Outcome outcome = stepOneUpdate(session);
            if (!outcome.executed()) {
                break;
            }
            updates++;
            lastPhase = outcome.phase();
        }
        final List<io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvent> events =
                session.events();
        final RegionTickManager.UpdateResult result = new RegionTickManager.UpdateResult(
                regionName, updates, ticksCompleted, stepTime, lastPhase,
                events, started);
        session.lastSummary(result.summary());
        return result;
    }

    private Outcome stepOneUpdate(SubtickSession session) {
        boolean triedFreshTick = false;
        if (!tickActive) {
            startControlledTick();
            triedFreshTick = true;
        }
        final PendingNeighborUpdate pending = pollPending();
        if (pending != null) {
            executePending(session, pending);
            return new Outcome(true, pending.subtickKind().phaseId());
        }
        while (true) {
            if (phase == Phase.DONE) {
                finishTick();
                if (!triedFreshTick) {
                    // The previous tick just ended: start the next controlled
                    // tick so pressing Update +1 crosses tick boundaries
                    // naturally without skipping a press.
                    triedFreshTick = true;
                    startControlledTick();
                    continue;
                }
                // A fresh tick had no executable work; stop instead of
                // spinning forever on an empty region.
                return new Outcome(false, "");
            }
            if (!phasePrepared) {
                preparePhase();
                phasePrepared = true;
            }
            final String executed = executeNextTopLevel(session);
            if (executed != null) {
                return new Outcome(true, executed);
            }
            phase = phase.next();
            phasePrepared = false;
        }
    }

    private void startControlledTick() {
        refreshRegion();
        if (bounds == null || settings == null) {
            tickActive = false;
            phase = Phase.DONE;
            return;
        }
        stepTime = manager.nextStepTime(level, regionName);
        phase = Phase.SCHEDULED_BLOCK;
        phasePrepared = false;
        tickActive = true;
        scheduledBlocks.clear();
        scheduledFluids.clear();
        randomChunks.clear();
        activeRandomChunk = null;
        blockEvents.clear();
        entities.clear();
        blockEntities.clear();
        // Do not clear rootPending/pendingStack/addedThisLayer here: external
        // block placement while frozen queues updates before the next tick
        // starts, and those must be executed by the following step.
    }

    private void finishTick() {
        tickActive = false;
        phase = Phase.DONE;
        phasePrepared = false;
        scheduledBlocks.clear();
        scheduledFluids.clear();
        randomChunks.clear();
        activeRandomChunk = null;
        blockEvents.clear();
        entities.clear();
        blockEntities.clear();
        rootPending.clear();
        pendingStack.clear();
        addedThisLayer.clear();
        ticksCompleted++;
    }

    private void preparePhase() {
        final ServerLevelTickInvoker invoker = (ServerLevelTickInvoker) (Object) level;
        switch (phase) {
            case SCHEDULED_BLOCK -> {
                scheduledBlocks.clear();
                scheduledBlocks.addAll(RegionTickManager.collectDueScheduledTicks(
                        level, bounds, stepTime, false));
            }
            case SCHEDULED_FLUID -> {
                scheduledFluids.clear();
                scheduledFluids.addAll(RegionTickManager.collectDueScheduledTicks(
                        level, bounds, stepTime, true));
            }
            case RANDOM_TICK -> {
                randomChunks.clear();
                activeRandomChunk = null;
                if (settings.randomTicks()) {
                    prepareRandomChunks();
                }
            }
            case BLOCK_EVENT -> {
                blockEvents.clear();
                final ObjectLinkedOpenHashSet<BlockEventData> queued = invoker.crythst$blockEvents();
                for (BlockEventData event : queued) {
                    if (bounds.contains(event.pos())) {
                        blockEvents.addLast(event);
                    }
                }
            }
            case ENTITY_TICK -> {
                entities.clear();
                for (Entity entity : level.getAllEntities()) {
                    if (entity.isRemoved() || entity.isPassenger()
                            || entity instanceof Player || entity instanceof Display) {
                        continue;
                    }
                    if (bounds.contains(entity.blockPosition())) {
                        entities.addLast(entity);
                    }
                }
            }
            case BLOCK_ENTITY_TICK -> prepareBlockEntities();
            case DONE -> {
            }
        }
    }

    private void prepareRandomChunks() {
        final long totalChunks = bounds.chunkCount();
        if (totalChunks <= 0L) {
            return;
        }
        final int budget = (int) Math.min(totalChunks, settings.maxChunksPerTick());
        final int speed = Math.max(0, RegionTickService.randomTickSpeed(level));
        final long start = Math.floorMod(chunkCursor, totalChunks);
        final int chunksX = bounds.chunkCountX();
        for (int i = 0; i < budget; i++) {
            final long index = (start + i) % totalChunks;
            final int chunkX = bounds.chunkMinX() + (int) (index % chunksX);
            final int chunkZ = bounds.chunkMinZ() + (int) (index / chunksX);
            final LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk != null) {
                randomChunks.addLast(new RandomChunkCursor(chunk, speed));
            }
        }
        chunkCursor = (start + budget) % totalChunks;
        manager.runtime().setClock(regionName,
                new WorldRuntime.RegionClock(level.getGameTime(), chunkCursor));
    }

    private void prepareBlockEntities() {
        blockEntities.clear();
        final long totalChunks = bounds.chunkCount();
        if (totalChunks <= 0L) {
            return;
        }
        final int budget = (int) Math.min(totalChunks, settings.maxChunksPerTick());
        final long start = Math.floorMod(chunkCursor, totalChunks);
        final int chunksX = bounds.chunkCountX();
        for (int i = 0; i < budget; i++) {
            final long index = (start + i) % totalChunks;
            final int chunkX = bounds.chunkMinX() + (int) (index % chunksX);
            final int chunkZ = bounds.chunkMinZ() + (int) (index / chunksX);
            final LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null || chunk.getFullStatus() == null
                    || !chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)) {
                continue;
            }
            final LevelChunkTickAccessor accessor = (LevelChunkTickAccessor) (Object) chunk;
            final Map<BlockPos, ?> tickers = accessor.crythst$blockEntityTickers();
            for (Map.Entry<BlockPos, ?> entry : List.copyOf(tickers.entrySet())) {
                final BlockPos pos = entry.getKey();
                if (!bounds.contains(pos)) {
                    continue;
                }
                if (entry.getValue() instanceof TickingBlockEntity ticker && !ticker.isRemoved()) {
                    blockEntities.addLast(new BlockEntityTask(pos, ticker));
                }
            }
        }
        chunkCursor = (start + budget) % totalChunks;
        manager.runtime().setClock(regionName,
                new WorldRuntime.RegionClock(level.getGameTime(), chunkCursor));
    }

    /** Executes the next top-level phase update, or returns null if exhausted. */
    private String executeNextTopLevel(SubtickSession session) {
        final ServerLevelTickInvoker invoker = (ServerLevelTickInvoker) (Object) level;
        switch (phase) {
            case SCHEDULED_BLOCK -> {
                while (!scheduledBlocks.isEmpty()) {
                    final ScheduledTick<?> tick = scheduledBlocks.pollFirst();
                    if (executeScheduled(session, tick, false)) {
                        return SubtickKind.SCHEDULED_BLOCK.phaseId();
                    }
                }
                return null;
            }
            case SCHEDULED_FLUID -> {
                while (!scheduledFluids.isEmpty()) {
                    final ScheduledTick<?> tick = scheduledFluids.pollFirst();
                    if (executeScheduled(session, tick, true)) {
                        return SubtickKind.SCHEDULED_FLUID.phaseId();
                    }
                }
                return null;
            }
            case RANDOM_TICK -> {
                final RandomAction action = nextRandomAction();
                if (action == null) {
                    return null;
                }
                executeRandomAction(session, action);
                return SubtickKind.RANDOM_TICK.phaseId();
            }
            case BLOCK_EVENT -> {
                while (!blockEvents.isEmpty()) {
                    final BlockEventData event = blockEvents.pollFirst();
                    if (executeBlockEvent(session, invoker, event)) {
                        return SubtickKind.BLOCK_EVENT.phaseId();
                    }
                }
                return null;
            }
            case ENTITY_TICK -> {
                while (!entities.isEmpty()) {
                    final Entity entity = entities.pollFirst();
                    if (entity == null || entity.isRemoved()) {
                        continue;
                    }
                    beginExecution(session, false);
                    try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                        level.tickNonPassenger(entity);
                    } finally {
                        endExecution();
                    }
                    return SubtickKind.ENTITY_TICK.phaseId();
                }
                return null;
            }
            case BLOCK_ENTITY_TICK -> {
                while (!blockEntities.isEmpty()) {
                    final BlockEntityTask task = blockEntities.pollFirst();
                    if (task == null || task.ticker().isRemoved()) {
                        continue;
                    }
                    beginExecution(session, false);
                    SubtickEvents.enterBlockEntityTicks(level);
                    try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                        task.ticker().tick();
                    } finally {
                        SubtickEvents.exitBlockEntityTicks();
                        endExecution();
                    }
                    return SubtickKind.BLOCK_ENTITY_TICK.phaseId();
                }
                return null;
            }
            case DONE -> {
                return null;
            }
        }
        return null;
    }

    private PendingNeighborUpdate pollPending() {
        if (!addedThisLayer.isEmpty()) {
            for (int i = addedThisLayer.size() - 1; i >= 0; i--) {
                pendingStack.push(addedThisLayer.get(i));
            }
            addedThisLayer.clear();
        }
        if (!pendingStack.isEmpty()) {
            return pendingStack.pop();
        }
        if (!rootPending.isEmpty()) {
            return rootPending.removeFirst();
        }
        return null;
    }

    private boolean executePending(SubtickSession session, PendingNeighborUpdate update) {
        if (update.kind() == PendingNeighborUpdate.Kind.MULTI_NEIGHBOR) {
            return executeMultiNeighbor(session, update);
        }
        final BlockPos pos = update.pos();
        final BlockState before = level.getBlockState(pos);
        final SubtickKind kind = update.subtickKind();
        final String detail;
        if (update.kind() == PendingNeighborUpdate.Kind.SHAPE) {
            detail = "flags=" + update.flags()
                    + " direction=" + update.direction()
                    + " depth=" + update.depth()
                    + " neighbor=" + update.state()
                    + " target=" + before;
        } else {
            detail = "orientation=" + update.orientation()
                    + " movedByPiston=" + update.movedByPiston()
                    + " block=" + update.block()
                    + " target=" + before;
        }
        beginExecution(session, true);
        try {
            SubtickEvents.record(level, kind, pos, update.source(),
                    update.state() == null ? update.block() : update.state().getBlock(),
                    kind.phaseId(), update.depth(), detail);
            try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                switch (update.kind()) {
                    case NEIGHBOR_SIMPLE -> NeighborUpdater.executeUpdate(level, before, pos,
                            update.block(), update.orientation(), false);
                    case NEIGHBOR_FULL -> NeighborUpdater.executeUpdate(level, update.state(), pos,
                            update.block(), update.orientation(), update.movedByPiston());
                    case SHAPE -> NeighborUpdater.executeShapeUpdate(level, update.direction(),
                            pos, update.source(), update.state(), update.flags(), update.depth());
                    case MULTI_NEIGHBOR -> {
                    }
                }
            }
        } finally {
            endExecution();
        }
        return true;
    }

    private boolean executeMultiNeighbor(SubtickSession session, PendingNeighborUpdate update) {
        final Direction[] order = NeighborUpdater.UPDATE_ORDER;
        int index = update.index();
        if (index >= order.length) {
            return false;
        }
        final Direction direction = order[index];
        final int nextIndex = index + 1;
        final BlockPos target = update.pos().relative(direction);
        final BlockState before = level.getBlockState(target);
        Orientation baseOrientation = update.orientation();
        Orientation effective = baseOrientation;
        if (level.enabledFeatures().contains(FeatureFlags.REDSTONE_EXPERIMENTS)) {
            if (baseOrientation == null) {
                baseOrientation = ExperimentalRedstoneUtils.initialOrientation(level,
                        update.direction() == null ? null : update.direction().getOpposite(),
                        null);
            }
            effective = baseOrientation.withFront(direction);
        }
        int adjustedNext = nextIndex;
        if (adjustedNext < order.length && order[adjustedNext] == update.direction()) {
            adjustedNext++;
        }
        if (adjustedNext < order.length) {
            pendingStack.push(update.withMultiProgress(adjustedNext, baseOrientation));
        }
        final String detail = "orientation=" + effective
                + " multi=true direction=" + direction
                + " source=" + update.pos().toShortString()
                + " block=" + update.block()
                + " target=" + before;
        beginExecution(session, true);
        try {
            SubtickEvents.record(level, SubtickKind.NEIGHBOR, target, update.pos(),
                    update.block(), SubtickKind.NEIGHBOR.phaseId(), 0, detail);
            try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                NeighborUpdater.executeUpdate(level, before, target, update.block(),
                        effective, false);
            }
        } finally {
            endExecution();
        }
        return true;
    }

    private boolean executeScheduled(SubtickSession session, ScheduledTick<?> tick,
                                     boolean fluid) {
        if (tick == null) {
            return false;
        }
        final BlockPos pos = tick.pos();
        if (!bounds.contains(pos)) {
            return false;
        }
        final LevelTicks<?> ticks = fluid ? level.getFluidTicks() : level.getBlockTicks();
        final Long2ObjectMap<LevelChunkTicks<?>> containers =
                ((LevelTicksAccessor) (Object) ticks).crythst$allContainers();
        final LevelChunkTicks<?> container = containers.get(ChunkPos.pack(pos));
        if (container == null) {
            return false;
        }
        removeScheduled(container, tick);
        final ServerLevelTickInvoker invoker = (ServerLevelTickInvoker) (Object) level;
        beginExecution(session, false);
        try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
            if (!fluid && tick.type() instanceof Block block) {
                invoker.crythst$tickBlock(pos, block);
            } else if (fluid && tick.type() instanceof Fluid fluidType) {
                invoker.crythst$tickFluid(pos, fluidType);
            }
        } finally {
            endExecution();
        }
        return true;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static void removeScheduled(LevelChunkTicks container, ScheduledTick<?> tick) {
        container.removeIf(candidate -> candidate == tick);
    }

    private boolean executeBlockEvent(SubtickSession session, ServerLevelTickInvoker invoker,
                                      BlockEventData event) {
        final ObjectLinkedOpenHashSet<BlockEventData> events = invoker.crythst$blockEvents();
        if (!events.remove(event)) {
            return false;
        }
        if (!level.shouldTickBlocksAt(event.pos())) {
            events.add(event);
            return false;
        }
        beginExecution(session, false);
        final boolean handled;
        try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
            handled = invoker.crythst$doBlockEvent(event);
        } finally {
            endExecution();
        }
        if (handled) {
            RegionTickManager.broadcastBlockEvent(level, event);
        }
        return true;
    }

    private RandomAction nextRandomAction() {
        while (true) {
            if (activeRandomChunk == null) {
                if (randomChunks.isEmpty()) {
                    return null;
                }
                activeRandomChunk = randomChunks.pollFirst();
            }
            if (level.getChunkSource().getChunkNow(
                    activeRandomChunk.chunk.getPos().getMinBlockX() >> 4,
                    activeRandomChunk.chunk.getPos().getMinBlockZ() >> 4)
                    != activeRandomChunk.chunk) {
                activeRandomChunk = null;
                continue;
            }
            final RandomAction action = activeRandomChunk.next();
            if (action != null) {
                return action;
            }
            activeRandomChunk = null;
        }
    }

    private void executeRandomAction(SubtickSession session, RandomAction action) {
        beginExecution(session, false);
        try {
            if (action.precipitation()) {
                SubtickEvents.recordRandomTick(level, action.pos(), null,
                        "precipitation pos=" + action.pos().toShortString());
                try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                    level.tickPrecipitation(action.pos());
                }
            } else {
                final BlockState state = action.state();
                final FluidState fluid = state.getFluidState();
                SubtickEvents.recordRandomTick(level, action.pos(), state.getBlock(),
                        "state=" + state + " fluid=" + fluid);
                try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                    if (state.isRandomlyTicking()) {
                        state.randomTick(level, action.pos(), level.getRandom());
                    }
                    if (fluid.isRandomlyTicking()) {
                        fluid.randomTick(level, action.pos(), level.getRandom());
                    }
                }
            }
        } finally {
            endExecution();
        }
    }

    private void beginExecution(SubtickSession session, boolean pending) {
        session.beginUpdate(stepTime);
        executingPending = pending;
        executing = true;
        manager.enterStepper(this);
    }

    private void endExecution() {
        manager.exitStepper(this);
        executing = false;
        executingPending = false;
    }

    private record Outcome(boolean executed, String phase) {
    }

    private record BlockEntityTask(BlockPos pos, TickingBlockEntity ticker) {
    }

    private record RandomAction(BlockPos pos, BlockState state, boolean precipitation) {
    }

    private final class RandomChunkCursor {
        private final LevelChunk chunk;
        private final int speed;
        private final int minX;
        private final int minZ;
        private final LevelChunkSection[] sections;
        private int precipitationIndex;
        private int sectionIndex;
        private int tickIndex;
        private int sectionBottom;
        private boolean sectionEntered;

        private RandomChunkCursor(LevelChunk chunk, int speed) {
            this.chunk = chunk;
            this.speed = speed;
            this.minX = chunk.getPos().getMinBlockX();
            this.minZ = chunk.getPos().getMinBlockZ();
            this.sections = chunk.getSections();
        }

        private RandomAction next() {
            while (!precipitationDone()) {
                precipitationIndex++;
                if (level.getRandom().nextInt(48) == 0) {
                    return new RandomAction(
                            level.getBlockRandomPos(minX, 0, minZ, 15), null, true);
                }
            }
            while (sectionIndex < sections.length) {
                if (!sectionEntered) {
                    if (!sections[sectionIndex].isRandomlyTicking()) {
                        sectionIndex++;
                        continue;
                    }
                    sectionBottom = SectionPos.sectionToBlockCoord(
                            chunk.getSectionYFromSectionIndex(sectionIndex));
                    sectionEntered = true;
                    tickIndex = 0;
                }
                while (tickIndex < speed) {
                    tickIndex++;
                    final BlockPos pos = level.getBlockRandomPos(
                            minX, sectionBottom, minZ, 15);
                    final BlockState state = sections[sectionIndex].getBlockState(
                            pos.getX() - minX,
                            pos.getY() - sectionBottom,
                            pos.getZ() - minZ);
                    if (state.isRandomlyTicking()
                            || state.getFluidState().isRandomlyTicking()) {
                        return new RandomAction(pos, state, false);
                    }
                }
                sectionIndex++;
                sectionEntered = false;
            }
            return null;
        }

        private boolean precipitationDone() {
            return precipitationIndex >= speed;
        }
    }
}
