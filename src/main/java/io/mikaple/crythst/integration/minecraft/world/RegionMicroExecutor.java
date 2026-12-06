package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionMicroPlan;
import io.mikaple.crythst.api.world.RegionTickPhase;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldRegion;
import io.mikaple.crythst.mixin.LevelChunkTickAccessor;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.TickingBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Executes one micro-step of a region's {@link RegionMicroPlan}.
 *
 * <p>Only the phases whose sub-tick offset matches the requested micro-step run.
 * Work is executed under {@link RegionTickHooks#forcedTick()} so a frozen region
 * can be advanced deliberately without unfreezing the whole level tick. This is
 * the server-thread engine behind {@code /regiontick ... micro step} and the
 * frozen {@code step} path.</p>
 *
 * <p>Entity ticking only runs while the region is frozen, because a normal
 * server tick has already ticked those entities. Random chunk ticks and block
 * entities use the same bounded, rotating chunk cursor as
 * {@link RegionTickService}.</p>
 */
public final class RegionMicroExecutor {
    private RegionMicroExecutor() {
    }

    /**
     * Runs the phases due at {@code microStep}.
     *
     * @param runtime         runtime owning the region
     * @param region          registered region to advance
     * @param control         region control supplying the plan and frozen state
     * @param microStep       absolute micro-step counter
     * @param randomTickSpeed vanilla random-tick speed to pass to chunk ticks
     * @param startCursor     rotating chunk cursor from the region clock
     */
    public static MicroResult execute(WorldRuntime runtime, WorldRegion region,
                                      RegionTickControl control, int microStep,
                                      int randomTickSpeed, long startCursor) {
        Objects.requireNonNull(runtime, "runtime");
        Objects.requireNonNull(region, "region");
        Objects.requireNonNull(control, "control");
        final ServerLevel level = runtime.level();
        if (level.getServer() != null && !level.getServer().isSameThread()) {
            throw new IllegalStateException("region micro-steps must run on the server thread");
        }
        final RegionMicroPlan plan = control.microPlan();
        if (plan == null) {
            throw new IllegalStateException("region " + region.name() + " has no micro plan");
        }

        final long started = System.nanoTime();
        final RegionTickSettings settings = region.tickSettings();
        final RegionBounds bounds = region.bounds();
        final List<RegionTickPhase> phases = plan.phasesAt(microStep);
        final int speed = Math.max(0, randomTickSpeed);

        int entitiesTicked = 0;
        int randomChunks = 0;
        int blockEntitiesTicked = 0;
        int unloaded = 0;
        long cursor = startCursor;
        final List<String> notes = new ArrayList<>();

        try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
            for (RegionTickPhase phase : phases) {
                switch (phase) {
                    case ENTITY -> {
                        if (control.frozen()) {
                            entitiesTicked += tickEntities(level, bounds);
                        } else {
                            notes.add("entity phase skipped (region not frozen)");
                        }
                    }
                    case BLOCK_ENTITY -> {
                        final ChunkPass pass = visitChunks(level, bounds, settings, cursor,
                                chunk -> tickBlockEntities(chunk, bounds));
                        blockEntitiesTicked += pass.ticked();
                        unloaded += pass.unloaded();
                        cursor = pass.nextCursor();
                    }
                    case RANDOM -> {
                        if (!settings.randomTicks()) {
                            notes.add("random phase skipped (randomTicks disabled)");
                            continue;
                        }
                        final ChunkPass pass = visitChunks(level, bounds, settings, cursor,
                                chunk -> {
                                    level.tickChunk(chunk, speed);
                                    return 1;
                                });
                        randomChunks += pass.ticked();
                        unloaded += pass.unloaded();
                        cursor = pass.nextCursor();
                    }
                    case BLOCK, FLUID -> notes.add(phase.id()
                            + " phase is vanilla-owned and was not replayed");
                }
            }
        }

        return new MicroResult(region.name(), microStep, phases, entitiesTicked,
                randomChunks, blockEntitiesTicked, unloaded, cursor,
                String.join("; ", notes), started);
    }

    private static int tickEntities(ServerLevel level, RegionBounds bounds) {
        final List<Entity> due = new ArrayList<>();
        for (Entity entity : level.getAllEntities()) {
            if (entity.isRemoved()
                    || entity.isPassenger()
                    || entity instanceof Player
                    || entity instanceof Display) {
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

    private static int tickBlockEntities(LevelChunk chunk, RegionBounds bounds) {
        if (chunk.getFullStatus() == null
                || !chunk.getFullStatus().isOrAfter(FullChunkStatus.BLOCK_TICKING)) {
            return 0;
        }
        final LevelChunkTickAccessor accessor = (LevelChunkTickAccessor) (Object) chunk;
        final Map<BlockPos, ?> tickers = accessor.crythst$blockEntityTickers();
        int ticked = 0;
        for (Map.Entry<BlockPos, ?> entry : List.copyOf(tickers.entrySet())) {
            final BlockPos pos = entry.getKey();
            if (!bounds.contains(pos)) {
                continue;
            }
            if (!(entry.getValue() instanceof TickingBlockEntity ticker) || ticker.isRemoved()) {
                continue;
            }
            ticker.tick();
            ticked++;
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

    @FunctionalInterface
    private interface ChunkAction {
        /** Runs on one loaded chunk and returns the number of work items ticked. */
        int run(LevelChunk chunk);
    }

    private record ChunkPass(int ticked, int unloaded, long nextCursor) {
    }

    /**
     * Result of one micro-step.
     *
     * @param regionName         region that advanced
     * @param microStep          step that ran
     * @param phases             phases due at that step, in plan order
     * @param entitiesTicked     non-player entities ticked
     * @param randomChunks       chunks passed to {@code tickChunk}
     * @param blockEntitiesTicked block entities ticked inside the region
     * @param unloadedChunks     selected chunks skipped because they were not loaded
     * @param nextCursor         rotating chunk cursor for the next step
     * @param note               human-readable notes about skipped phases
     * @param startedNanos       internal start timestamp
     */
    public record MicroResult(String regionName, int microStep,
                              List<RegionTickPhase> phases, int entitiesTicked,
                              int randomChunks, int blockEntitiesTicked, int unloadedChunks,
                              long nextCursor, String note, long startedNanos) {
        public MicroResult {
            Objects.requireNonNull(regionName, "regionName");
            phases = List.copyOf(phases);
            note = note == null ? "" : note;
        }

        public double elapsedMillis() {
            return (System.nanoTime() - startedNanos) / 1_000_000.0;
        }

        /** One-line summary for command feedback. */
        public String summary() {
            final StringBuilder phaseList = new StringBuilder();
            for (RegionTickPhase phase : phases) {
                if (phaseList.length() > 0) {
                    phaseList.append(',');
                }
                phaseList.append(phase.id());
            }
            return "region=" + regionName + " microStep=" + microStep
                    + " phases=[" + phaseList + "]"
                    + " entities=" + entitiesTicked
                    + " randomChunks=" + randomChunks
                    + " blockEntities=" + blockEntitiesTicked
                    + " unloaded=" + unloadedChunks
                    + (note.isEmpty() ? "" : " (" + note + ")")
                    + String.format(java.util.Locale.ROOT, " %.2fms", elapsedMillis());
        }
    }
}
