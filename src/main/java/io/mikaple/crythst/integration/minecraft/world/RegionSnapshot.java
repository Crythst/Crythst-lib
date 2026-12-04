package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.RegionBounds;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * Immutable block-state and block-entity snapshot of a {@link RegionBounds}.
 *
 * <p>Coordinates in accessors are local to the snapshot: {@code (0,0,0)} is the
 * source region's west/north/min-Y corner. Snapshot state arrays are copied on
 * construction and never exposed, and block-entity NBT is copied both when
 * captured and when read.</p>
 */
public final class RegionSnapshot {
    private final RegionBounds sourceBounds;
    private final int sizeX;
    private final int sizeY;
    private final int sizeZ;
    private final BlockState[] states;
    private final Map<BlockPos, CompoundTag> blockEntities;

    private RegionSnapshot(RegionBounds sourceBounds, int sizeX, int sizeY, int sizeZ,
                           BlockState[] states, Map<BlockPos, CompoundTag> blockEntities) {
        this.sourceBounds = Objects.requireNonNull(sourceBounds, "sourceBounds");
        this.sizeX = sizeX;
        this.sizeY = sizeY;
        this.sizeZ = sizeZ;
        this.states = states.clone();
        final Map<BlockPos, CompoundTag> copied = new LinkedHashMap<>();
        blockEntities.forEach((pos, tag) -> copied.put(pos.immutable(), tag.copy()));
        this.blockEntities = Collections.unmodifiableMap(copied);
    }

    /**
     * Captures a region from a live level.
     *
     * @param includeBlockEntities whether full block-entity NBT should be saved
     */
    public static RegionSnapshot capture(ServerLevel level, RegionBounds bounds,
                                         boolean includeBlockEntities) {
        Objects.requireNonNull(level, "level");
        Objects.requireNonNull(bounds, "bounds");
        final long volume = bounds.volume();
        if (volume > Integer.MAX_VALUE) {
            throw new IllegalArgumentException("snapshot volume is too large: " + volume);
        }

        final int sizeX = bounds.sizeX();
        final int sizeY = bounds.sizeY();
        final int sizeZ = bounds.sizeZ();
        final BlockState[] states = new BlockState[(int) volume];
        final Map<BlockPos, CompoundTag> blockEntities = new LinkedHashMap<>();

        int index = 0;
        for (int y = 0; y < sizeY; y++) {
            for (int z = 0; z < sizeZ; z++) {
                for (int x = 0; x < sizeX; x++) {
                    final BlockPos world = new BlockPos(
                            bounds.west() + x, bounds.minY() + y, bounds.north() + z);
                    final BlockState state = level.getBlockState(world);
                    states[index++] = state;
                    if (includeBlockEntities && state.hasBlockEntity()) {
                        final BlockEntity entity = level.getBlockEntity(world);
                        if (entity != null) {
                            blockEntities.put(new BlockPos(x, y, z),
                                    entity.saveWithFullMetadata(level.registryAccess()));
                        }
                    }
                }
            }
        }
        return new RegionSnapshot(bounds, sizeX, sizeY, sizeZ, states, blockEntities);
    }

    public RegionBounds sourceBounds() {
        return sourceBounds;
    }

    public int sizeX() {
        return sizeX;
    }

    public int sizeY() {
        return sizeY;
    }

    public int sizeZ() {
        return sizeZ;
    }

    public long volume() {
        return (long) sizeX * (long) sizeY * (long) sizeZ;
    }

    /** Local block state at {@code (x,y,z)}. */
    public BlockState stateAt(int x, int y, int z) {
        return states[localIndex(x, y, z)];
    }

    /** Local block-entity NBT copy, or {@code null}. */
    public @Nullable CompoundTag blockEntityAt(int x, int y, int z) {
        final CompoundTag tag = blockEntities.get(new BlockPos(x, y, z));
        return tag == null ? null : tag.copy();
    }

    /** All block-entity NBT, keyed by local position; values are copies. */
    public Map<BlockPos, CompoundTag> blockEntities() {
        final Map<BlockPos, CompoundTag> copy = new LinkedHashMap<>();
        blockEntities.forEach((pos, tag) -> copy.put(pos, tag.copy()));
        return Collections.unmodifiableMap(copy);
    }

    /** Target bounds when the snapshot is pasted with its minimum corner at {@code targetMin}. */
    public RegionBounds targetBounds(BlockPos targetMin) {
        Objects.requireNonNull(targetMin, "targetMin");
        return new RegionBounds(
                targetMin.getX(),
                targetMin.getZ(),
                Math.addExact(targetMin.getX(), sizeX - 1),
                Math.addExact(targetMin.getZ(), sizeZ - 1),
                targetMin.getY(),
                Math.addExact(targetMin.getY(), sizeY - 1));
    }

    public String describe() {
        return "snapshot " + sizeX + "x" + sizeY + "x" + sizeZ
                + " source=" + sourceBounds.describe()
                + " blockEntities=" + blockEntities.size();
    }

    private int localIndex(int x, int y, int z) {
        if (x < 0 || x >= sizeX || y < 0 || y >= sizeY || z < 0 || z >= sizeZ) {
            throw new IndexOutOfBoundsException(
                    "local position (" + x + "," + y + "," + z + ") outside "
                            + sizeX + "x" + sizeY + "x" + sizeZ);
        }
        return (y * sizeZ + z) * sizeX + x;
    }
}
