package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.BlockChange;
import io.mikaple.crythst.api.world.FillMode;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.WorldEditBackend;
import io.mikaple.crythst.api.world.WorldEditBackends;
import io.mikaple.crythst.api.world.WorldEditOptions;
import io.mikaple.crythst.api.world.WorldEditResult;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Server-thread region editor.
 *
 * <p>The editor only reads the level and builds an immutable batch of
 * {@link BlockChange}s. Every write is delegated to
 * {@link WorldEditBackends#active()}, which is either an optional native
 * backend or {@link io.mikaple.crythst.api.world.VanillaWorldEditBackend}. It
 * never calls {@link ServerLevel#setBlock} itself.</p>
 *
 * <p>Options are applied twice for safety: the editor filters keep-existing,
 * air-source and no-op positions while building, and the backend re-checks the
 * live state before writing. {@link WorldEditOptions#maxBlocks()} and
 * {@link WorldEditOptions#chunkBatch()} bound the batch before it reaches the
 * backend.</p>
 */
public final class WorldEditor {
    private final ServerLevel level;
    private final WorldEditOptions options;

    public WorldEditor(ServerLevel level, WorldEditOptions options) {
        this.level = Objects.requireNonNull(level, "level");
        this.options = Objects.requireNonNull(options, "options");
    }

    public ServerLevel level() {
        return level;
    }

    public WorldEditOptions options() {
        return options;
    }

    /** Writes one block state without block-entity data. */
    public WorldEditResult set(BlockPos pos, BlockState state) {
        return set(pos, state, null);
    }

    /** Writes one block state and optionally loads full block-entity NBT. */
    public WorldEditResult set(BlockPos pos, BlockState state,
                               @Nullable CompoundTag blockEntityData) {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(state, "state");
        final EditSession session = new EditSession(options);
        final EditBuffers buffers = new EditBuffers();
        if (session.acceptPosition()) {
            write(buffers, pos, state,
                    options.updateBlockEntities() ? blockEntityData : null);
        }
        return dispatch(session, buffers);
    }

    /** Fills a region using the requested shape mode. */
    public WorldEditResult fill(RegionBounds bounds, BlockState state, FillMode mode) {
        Objects.requireNonNull(bounds, "bounds");
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(mode, "mode");
        final EditSession session = new EditSession(options);
        final EditBuffers buffers = new EditBuffers();

        forEachPosition(bounds, session, (x, y, z) -> {
            final BlockPos pos = new BlockPos(x, y, z);
            final boolean shell = x == bounds.west() || x == bounds.east()
                    || y == bounds.minY() || y == bounds.maxY()
                    || z == bounds.north() || z == bounds.south();
            if (!mode.appliesTo(shell)) {
                buffers.skipped++;
                return true;
            }
            if (mode.clearsInterior() && !shell) {
                write(buffers, pos, Blocks.AIR.defaultBlockState(), null);
                return true;
            }
            if (mode.onlyAirTargets() && !level.getBlockState(pos).isAir()) {
                buffers.skipped++;
                return true;
            }
            write(buffers, pos, state, null);
            return true;
        });
        return dispatch(session, buffers);
    }

    /** Replaces every block in the region with air. */
    public WorldEditResult clear(RegionBounds bounds) {
        Objects.requireNonNull(bounds, "bounds");
        final WorldEditOptions clearingOptions = options.withKeepExisting(false);
        return new WorldEditor(level, clearingOptions)
                .fill(bounds, Blocks.AIR.defaultBlockState(), FillMode.REPLACE);
    }

    /** Captures a read-only snapshot of the region. */
    public RegionSnapshot copy(RegionBounds bounds) {
        return RegionSnapshot.capture(level, bounds, options.updateBlockEntities());
    }

    /** Pastes a snapshot with its minimum corner at {@code targetMin}. */
    public WorldEditResult paste(RegionSnapshot snapshot, BlockPos targetMin) {
        Objects.requireNonNull(snapshot, "snapshot");
        Objects.requireNonNull(targetMin, "targetMin");
        final RegionBounds target = snapshot.targetBounds(targetMin);
        final EditSession session = new EditSession(options);
        final EditBuffers buffers = new EditBuffers();

        forEachPosition(target, session, (x, y, z) -> {
            final int localX = x - target.west();
            final int localY = y - target.minY();
            final int localZ = z - target.north();
            final BlockState state = snapshot.stateAt(localX, localY, localZ);
            if (state.isAir() && !options.replaceAir()) {
                buffers.skipped++;
                return true;
            }
            final CompoundTag data = options.updateBlockEntities()
                    ? snapshot.blockEntityAt(localX, localY, localZ) : null;
            write(buffers, new BlockPos(x, y, z), state, data);
            return true;
        });
        return dispatch(session, buffers);
    }

    /** Copies a region and pastes it at {@code targetMin}. */
    public WorldEditResult clone(RegionBounds bounds, BlockPos targetMin) {
        return paste(copy(bounds), targetMin);
    }

    /**
     * Applies an already-prepared immutable batch through the active backend.
     * Blueprint loaders and other external producers use this instead of
     * touching {@link ServerLevel#setBlock} directly.
     *
     * <p>The same option limits are honoured: entries beyond
     * {@link WorldEditOptions#maxBlocks()} or the chunk-column budget are
     * dropped and reported through {@link WorldEditResult#limitReached()}.</p>
     */
    public WorldEditResult apply(List<BlockChange> changes) {
        Objects.requireNonNull(changes, "changes");
        final List<BlockChange> accepted = new ArrayList<>(
                Math.min(changes.size(), options.maxBlocks()));
        final java.util.Set<Long> chunks = new java.util.HashSet<>();
        boolean limited = false;
        for (BlockChange change : changes) {
            if (change == null) {
                continue;
            }
            if (accepted.size() >= options.maxBlocks()) {
                limited = true;
                break;
            }
            final BlockPos pos = change.pos();
            final long chunkKey = ((long) (pos.getX() >> 4) << 32)
                    ^ ((pos.getZ() >> 4) & 0xFFFFFFFFL);
            if (!chunks.contains(chunkKey)) {
                if (chunks.size() >= options.chunkBatch()) {
                    limited = true;
                    break;
                }
                chunks.add(chunkKey);
            }
            accepted.add(change);
        }
        return applyBatch(level, accepted, options, changes.size(),
                changes.size() - accepted.size(), limited);
    }

    private void write(EditBuffers buffers, BlockPos pos, BlockState state,
                       @Nullable CompoundTag blockEntityData) {
        final BlockState previous = level.getBlockState(pos);
        if (options.keepExisting() && !previous.isAir()) {
            buffers.skipped++;
            return;
        }
        final boolean writesBlockEntity = options.updateBlockEntities()
                && blockEntityData != null;
        if (previous.equals(state) && !writesBlockEntity) {
            buffers.skipped++;
            return;
        }
        buffers.changes.add(new BlockChange(pos, state,
                writesBlockEntity ? blockEntityData : null, previous));
    }

    /**
     * Routes a prepared batch through the active backend and merges editor-side
     * skip/limit counts. Package-private so the routing contract can be tested
     * without constructing a live server level.
     */
    static WorldEditResult applyBatch(ServerLevel level, List<BlockChange> changes,
                                      WorldEditOptions options, long visited,
                                      long skipped, boolean limitReached) {
        Objects.requireNonNull(changes, "changes");
        Objects.requireNonNull(options, "options");
        if (changes.isEmpty()) {
            return new WorldEditResult(0, visited, skipped, 0, 0, limitReached);
        }
        final WorldEditBackend backend = WorldEditBackends.active();
        final WorldEditResult result;
        try {
            result = Objects.requireNonNull(
                    backend.apply(level, List.copyOf(changes), options),
                    "world edit backend " + backend.id() + " returned null");
        } catch (RuntimeException error) {
            throw new IllegalStateException(
                    "world edit backend " + backend.id() + " failed", error);
        }
        return new WorldEditResult(
                result.changed(),
                visited,
                skipped + result.skipped(),
                result.failed(),
                result.elapsedNanos(),
                limitReached || result.limitReached());
    }

    private WorldEditResult dispatch(EditSession session, EditBuffers buffers) {
        return applyBatch(level, buffers.changes, options, session.visited,
                buffers.skipped, session.limitReached);
    }

    private static void forEachPosition(RegionBounds bounds, EditSession session,
                                        PositionAction action) {
        final int minChunkX = bounds.chunkMinX();
        final int maxChunkX = bounds.chunkMaxX();
        final int minChunkZ = bounds.chunkMinZ();
        final int maxChunkZ = bounds.chunkMaxZ();
        int chunks = 0;

        for (int chunkX = minChunkX; chunkX <= maxChunkX; chunkX++) {
            for (int chunkZ = minChunkZ; chunkZ <= maxChunkZ; chunkZ++) {
                if (chunks >= session.options.chunkBatch()) {
                    session.limitReached = true;
                    return;
                }
                chunks++;
                final int minX = Math.max(bounds.west(), chunkX * 16);
                final int maxX = Math.min(bounds.east(), chunkX * 16 + 15);
                final int minZ = Math.max(bounds.north(), chunkZ * 16);
                final int maxZ = Math.min(bounds.south(), chunkZ * 16 + 15);
                for (int y = bounds.minY(); y <= bounds.maxY(); y++) {
                    for (int x = minX; x <= maxX; x++) {
                        for (int z = minZ; z <= maxZ; z++) {
                            if (!session.acceptPosition()) {
                                return;
                            }
                            if (!action.apply(x, y, z)) {
                                return;
                            }
                        }
                    }
                }
            }
        }
    }

    private static final class EditSession {
        private final WorldEditOptions options;
        private long visited;
        private boolean limitReached;

        private EditSession(WorldEditOptions options) {
            this.options = options;
        }

        private boolean acceptPosition() {
            if (visited >= options.maxBlocks()) {
                limitReached = true;
                return false;
            }
            visited++;
            return true;
        }
    }

    private static final class EditBuffers {
        private final List<BlockChange> changes = new ArrayList<>();
        private long skipped;
    }

    @FunctionalInterface
    private interface PositionAction {
        boolean apply(int x, int y, int z);
    }
}
