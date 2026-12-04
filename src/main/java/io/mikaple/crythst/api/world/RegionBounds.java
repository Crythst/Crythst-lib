package io.mikaple.crythst.api.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.phys.AABB;

import java.util.Objects;
import java.util.Optional;

/**
 * Inclusive block bounds for a world region.
 *
 * <p>Horizontal coordinates use Minecraft's north/south convention:</p>
 * <ul>
 *   <li>{@code west} is the minimum X coordinate,</li>
 *   <li>{@code east} is the maximum X coordinate,</li>
 *   <li>{@code north} is the minimum Z coordinate ({@code -Z}),</li>
 *   <li>{@code south} is the maximum Z coordinate ({@code +Z}).</li>
 * </ul>
 *
 * <p>In other words the WN-ES notation means "west/north corner to
 * east/south corner": {@code west <= east} and {@code north <= south}.
 * Every constructor canonicalises the two horizontal corners, so
 * {@code new RegionBounds(10, 20, -5, -2, ...)} becomes
 * {@code west=-5, north=-2, east=10, south=20}.</p>
 *
 * <p>Y is deliberately <strong>not</strong> part of the WN-ES notation. It is
 * always stored separately as an inclusive {@code minY <= maxY} range and is
 * canonicalised independently. Bounds are inclusive: a single block has
 * {@code west == east}, {@code north == south} and {@code minY == maxY}, and
 * {@link #volume()} is the number of block positions covered.</p>
 */
public record RegionBounds(int west, int north, int east, int south, int minY, int maxY) {
    /** NBT key for {@link #west()}. */
    public static final String TAG_WEST = "West";
    /** NBT key for {@link #north()}. */
    public static final String TAG_NORTH = "North";
    /** NBT key for {@link #east()}. */
    public static final String TAG_EAST = "East";
    /** NBT key for {@link #south()}. */
    public static final String TAG_SOUTH = "South";
    /** NBT key for {@link #minY()}. */
    public static final String TAG_MIN_Y = "MinY";
    /** NBT key for {@link #maxY()}. */
    public static final String TAG_MAX_Y = "MaxY";

    public RegionBounds {
        if (west > east) {
            final int value = west;
            west = east;
            east = value;
        }
        if (north > south) {
            final int value = north;
            north = south;
            south = value;
        }
        if (minY > maxY) {
            final int value = minY;
            minY = maxY;
            maxY = value;
        }
    }

    /** Creates canonical bounds from two arbitrary block corners. */
    public static RegionBounds fromCorners(int x1, int z1, int x2, int z2, int minY, int maxY) {
        return new RegionBounds(x1, z1, x2, z2, minY, maxY);
    }

    /** Creates canonical bounds from two arbitrary block positions. */
    public static RegionBounds fromCorners(BlockPos first, BlockPos second) {
        Objects.requireNonNull(first, "first");
        Objects.requireNonNull(second, "second");
        return new RegionBounds(first.getX(), first.getZ(), second.getX(), second.getZ(),
                first.getY(), second.getY());
    }

    /**
     * Creates bounds covering whole chunks. The block range is
     * {@code chunkMin * 16} through {@code chunkMax * 16 + 15}; chunk ranges are
     * canonicalised through the normal constructor.
     */
    public static RegionBounds fromChunkRange(int chunkMinX, int chunkMinZ,
                                              int chunkMaxX, int chunkMaxZ,
                                              int minY, int maxY) {
        return new RegionBounds(
                multiplyChunk(chunkMinX), multiplyChunk(chunkMinZ),
                addChunkOffset(multiplyChunk(chunkMaxX)), addChunkOffset(multiplyChunk(chunkMaxZ)),
                minY, maxY);
    }

    /** Reads bounds previously written by {@link #toTag()}. */
    public static RegionBounds fromTag(CompoundTag tag) {
        Objects.requireNonNull(tag, "tag");
        return new RegionBounds(
                tag.getIntOr(TAG_WEST, 0),
                tag.getIntOr(TAG_NORTH, 0),
                tag.getIntOr(TAG_EAST, 0),
                tag.getIntOr(TAG_SOUTH, 0),
                tag.getIntOr(TAG_MIN_Y, 0),
                tag.getIntOr(TAG_MAX_Y, 0));
    }

    /** Immutable NBT snapshot of these bounds. */
    public CompoundTag toTag() {
        final CompoundTag tag = new CompoundTag();
        tag.putInt(TAG_WEST, west);
        tag.putInt(TAG_NORTH, north);
        tag.putInt(TAG_EAST, east);
        tag.putInt(TAG_SOUTH, south);
        tag.putInt(TAG_MIN_Y, minY);
        tag.putInt(TAG_MAX_Y, maxY);
        return tag;
    }

    /** Whether the inclusive block position is inside these bounds. */
    public boolean contains(int x, int y, int z) {
        return x >= west && x <= east
                && y >= minY && y <= maxY
                && z >= north && z <= south;
    }

    /** Whether the block position is inside these bounds. */
    public boolean contains(BlockPos pos) {
        Objects.requireNonNull(pos, "pos");
        return contains(pos.getX(), pos.getY(), pos.getZ());
    }

    /** Whether the chunk column overlaps these bounds horizontally. */
    public boolean containsChunk(int chunkX, int chunkZ) {
        return chunkX >= chunkMinX() && chunkX <= chunkMaxX()
                && chunkZ >= chunkMinZ() && chunkZ <= chunkMaxZ();
    }

    /** Inclusive X size. */
    public int sizeX() {
        return east - west + 1;
    }

    /** Inclusive Y size. */
    public int sizeY() {
        return maxY - minY + 1;
    }

    /** Inclusive Z size. */
    public int sizeZ() {
        return south - north + 1;
    }

    /** Number of block positions in these bounds. */
    public long volume() {
        return (long) sizeX() * (long) sizeY() * (long) sizeZ();
    }

    /** Whether these bounds overlap the other bounds. */
    public boolean intersects(RegionBounds other) {
        Objects.requireNonNull(other, "other");
        return west <= other.east && east >= other.west
                && north <= other.south && south >= other.north
                && minY <= other.maxY && maxY >= other.minY;
    }

    /** Inclusive intersection, or empty when the bounds do not overlap. */
    public Optional<RegionBounds> intersection(RegionBounds other) {
        Objects.requireNonNull(other, "other");
        if (!intersects(other)) {
            return Optional.empty();
        }
        return Optional.of(new RegionBounds(
                Math.max(west, other.west), Math.max(north, other.north),
                Math.min(east, other.east), Math.min(south, other.south),
                Math.max(minY, other.minY), Math.min(maxY, other.maxY)));
    }

    /** Grows or shrinks every axis by the given amounts (inclusive). */
    public RegionBounds expand(int dx, int dy, int dz) {
        return new RegionBounds(
                Math.subtractExact(west, dx), Math.subtractExact(north, dz),
                Math.addExact(east, dx), Math.addExact(south, dz),
                Math.subtractExact(minY, dy), Math.addExact(maxY, dy));
    }

    /** Grows or shrinks every axis by the same amount. */
    public RegionBounds expand(int amount) {
        return expand(amount, amount, amount);
    }

    /** Grows or shrinks only the horizontal axes. */
    public RegionBounds expandHorizontal(int amount) {
        return expand(amount, 0, amount);
    }

    /** Smallest bounds containing both this region and the other one. */
    public RegionBounds expandToInclude(RegionBounds other) {
        Objects.requireNonNull(other, "other");
        return new RegionBounds(
                Math.min(west, other.west), Math.min(north, other.north),
                Math.max(east, other.east), Math.max(south, other.south),
                Math.min(minY, other.minY), Math.max(maxY, other.maxY));
    }

    /** Minimum chunk X touched by this region. */
    public int chunkMinX() {
        return Math.floorDiv(west, 16);
    }

    /** Maximum chunk X touched by this region. */
    public int chunkMaxX() {
        return Math.floorDiv(east, 16);
    }

    /** Minimum chunk Z touched by this region. */
    public int chunkMinZ() {
        return Math.floorDiv(north, 16);
    }

    /** Maximum chunk Z touched by this region. */
    public int chunkMaxZ() {
        return Math.floorDiv(south, 16);
    }

    /** Number of chunk columns along X. */
    public int chunkCountX() {
        return chunkMaxX() - chunkMinX() + 1;
    }

    /** Number of chunk columns along Z. */
    public int chunkCountZ() {
        return chunkMaxZ() - chunkMinZ() + 1;
    }

    /** Number of chunk columns overlapping this region. */
    public long chunkCount() {
        return (long) chunkCountX() * (long) chunkCountZ();
    }

    /** Converts the inclusive block bounds to a vanilla AABB with exclusive maxima. */
    public AABB toAabb() {
        return new AABB(west, minY, north,
                (double) east + 1.0, (double) maxY + 1.0, (double) south + 1.0);
    }

    /** Compact human-readable form using the WN-ES notation. */
    public String describe() {
        return "WN-ES[" + west + "," + north + " -> " + east + "," + south
                + "] Y[" + minY + ".." + maxY + "]";
    }

    private static int multiplyChunk(int chunk) {
        return Math.multiplyExact(chunk, 16);
    }

    private static int addChunkOffset(int block) {
        return Math.addExact(block, 15);
    }
}
