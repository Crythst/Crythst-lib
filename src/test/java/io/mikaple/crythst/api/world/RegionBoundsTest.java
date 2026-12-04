package io.mikaple.crythst.api.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionBoundsTest {
    @Test
    void constructorsCanonicaliseEveryAxis() {
        final RegionBounds bounds = new RegionBounds(10, 20, -5, -2, 100, 64);

        assertEquals(-5, bounds.west());
        assertEquals(-2, bounds.north());
        assertEquals(10, bounds.east());
        assertEquals(20, bounds.south());
        assertEquals(64, bounds.minY());
        assertEquals(100, bounds.maxY());
    }

    @Test
    void fromCornersUsesMinecraftNorthNegativeZ() {
        final RegionBounds bounds = RegionBounds.fromCorners(
                new BlockPos(4, 70, -9), new BlockPos(-3, 60, 5));

        assertEquals(-3, bounds.west());
        assertEquals(-9, bounds.north(), "north is the minimum Z coordinate");
        assertEquals(4, bounds.east());
        assertEquals(5, bounds.south(), "south is the maximum Z coordinate");
        assertEquals(60, bounds.minY());
        assertEquals(70, bounds.maxY());
        assertTrue(bounds.contains(new BlockPos(-3, 60, -9)));
        assertTrue(bounds.contains(new BlockPos(4, 70, 5)));
        assertFalse(bounds.contains(new BlockPos(5, 60, 5)));
        assertFalse(bounds.contains(new BlockPos(4, 59, 5)));
    }

    @Test
    void sizesAndVolumeAreInclusive() {
        final RegionBounds bounds = new RegionBounds(0, 0, 1, 2, 3, 5);

        assertEquals(2, bounds.sizeX());
        assertEquals(3, bounds.sizeY());
        assertEquals(3, bounds.sizeZ());
        assertEquals(18L, bounds.volume());
        assertEquals(1, RegionBounds.fromCorners(4, 4, 4, 4, 4, 4).volume());
    }

    @Test
    void intersectionsAreInclusiveAndOptional() {
        final RegionBounds left = new RegionBounds(0, 0, 10, 10, 0, 10);
        final RegionBounds right = new RegionBounds(10, 10, 20, 20, 10, 20);
        final RegionBounds apart = new RegionBounds(11, 0, 20, 20, 0, 10);

        assertTrue(left.intersects(right));
        assertEquals(new RegionBounds(10, 10, 10, 10, 10, 10),
                left.intersection(right).orElseThrow());
        assertFalse(left.intersects(apart));
        assertTrue(left.intersection(apart).isEmpty());
    }

    @Test
    void chunkRangesUseFloorDivisionForNegativeCoordinates() {
        final RegionBounds bounds = new RegionBounds(-1, -1, 16, 16, 0, 0);

        assertEquals(-1, bounds.chunkMinX());
        assertEquals(1, bounds.chunkMaxX());
        assertEquals(-1, bounds.chunkMinZ());
        assertEquals(1, bounds.chunkMaxZ());
        assertEquals(3, bounds.chunkCountX());
        assertEquals(3, bounds.chunkCountZ());
        assertEquals(9L, bounds.chunkCount());
        assertTrue(bounds.containsChunk(-1, -1));
        assertTrue(bounds.containsChunk(1, 1));
        assertFalse(bounds.containsChunk(2, 1));
    }

    @Test
    void fromChunkRangeCoversWholeChunks() {
        final RegionBounds bounds = RegionBounds.fromChunkRange(-2, 3, -1, 4, -64, 320);

        assertEquals(-32, bounds.west());
        assertEquals(48, bounds.north());
        assertEquals(-1, bounds.east());
        assertEquals(79, bounds.south());
        assertEquals(2, bounds.chunkCountX());
        assertEquals(2, bounds.chunkCountZ());
    }

    @Test
    void expandAndIncludeStayCanonical() {
        final RegionBounds base = new RegionBounds(0, 0, 4, 4, 0, 4);
        assertEquals(new RegionBounds(-2, -2, 6, 6, -2, 6), base.expand(2));
        assertEquals(new RegionBounds(-1, -1, 5, 5, 0, 4), base.expandHorizontal(1));
        assertEquals(new RegionBounds(0, 0, 10, 10, 0, 10),
                base.expandToInclude(new RegionBounds(10, 10, 10, 10, 10, 10)));
    }

    @Test
    void aabbUsesExclusiveMaxima() {
        final var box = new RegionBounds(1, 2, 3, 4, 5, 6).toAabb();
        assertEquals(1.0, box.minX);
        assertEquals(2.0, box.minZ);
        assertEquals(5.0, box.minY);
        assertEquals(4.0, box.maxX);
        assertEquals(5.0, box.maxZ);
        assertEquals(7.0, box.maxY);
    }

    @Test
    void xzOnlyHasNoVerticalRangeAndIgnoresY() {
        final RegionBounds bounds = RegionBounds.xzOnly(10, 20, -5, -2);

        assertEquals(-5, bounds.west());
        assertEquals(-2, bounds.north());
        assertEquals(10, bounds.east());
        assertEquals(20, bounds.south());
        assertFalse(bounds.hasYRange());
        assertEquals(0, bounds.sizeY());
        assertEquals(0L, bounds.volume());
        assertEquals(16L * 23L, bounds.horizontalArea());
        assertTrue(bounds.contains(0, Integer.MIN_VALUE, 0));
        assertTrue(bounds.contains(0, Integer.MAX_VALUE, 0));
        assertFalse(bounds.contains(-6, 0, 0));
        assertTrue(bounds.describe().contains("Y[any]"));
    }

    @Test
    void xzOnlyIntersectsAndExpandsHorizontally() {
        final RegionBounds a = RegionBounds.xzOnly(0, 0, 10, 10);
        final RegionBounds b = RegionBounds.xzOnly(10, 10, 20, 20);

        assertTrue(a.intersects(b));
        assertEquals(RegionBounds.xzOnly(10, 10, 10, 10), a.intersection(b).orElseThrow());
        assertEquals(RegionBounds.xzOnly(-2, -2, 12, 12), a.expand(2));
    }

    @Test
    void xzOnlyNbtRoundTripKeepsAbsentVerticalRange() {
        final RegionBounds bounds = RegionBounds.xzOnly(-1, -2, 3, 4);
        final RegionBounds restored = RegionBounds.fromTag(bounds.toTag());

        assertEquals(bounds, restored);
        assertFalse(restored.hasYRange());
    }

    @Test
    void nbtRoundTripKeepsCanonicalBounds() {
        final RegionBounds bounds = new RegionBounds(-1, -2, 3, 4, -64, 320);
        final CompoundTag tag = bounds.toTag();

        assertEquals(bounds, RegionBounds.fromTag(tag));
        assertEquals(-2, RegionBounds.fromTag(tag).north());
        assertEquals(320, RegionBounds.fromTag(tag).maxY());
    }
}
