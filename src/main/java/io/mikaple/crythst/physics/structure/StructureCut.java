package io.mikaple.crythst.physics.structure;

import org.joml.Vector3d;
import org.joml.Vector3dc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * An ordered set of half-space clips applied to a structure's voxel grid.
 *
 * <p>The planes are expressed in structure-local <em>voxel</em> coordinates, the
 * same coordinates used by {@code VoxelVolume}. A structure keeps the
 * intersection of every half-space in the list, so a structure that was cut
 * twice keeps the wedge of the first cut intersected with the half-space of the
 * second cut. The order is the order in which the cuts were applied and matters
 * for the pieces produced by a cut: the positive piece appends the new
 * half-space to the parent's list, the negative piece appends the flipped
 * half-space.</p>
 *
 * <p>The collider and the renderer clip block geometry against these planes
 * and texture the resulting cut faces with the block's side texture.</p>
 */
public final class StructureCut {
    /**
     * One half-space clip. Points with a non-negative signed distance are kept
     * when {@code keepPositive} is set, points with a non-positive distance
     * otherwise.
     */
    public record HalfSpace(Vector3d origin, Vector3d normal, boolean keepPositive) {
        public HalfSpace {
            if (origin == null || normal == null) {
                throw new IllegalArgumentException("cut origin and normal must not be null");
            }
            origin = new Vector3d(origin);
            normal = new Vector3d(normal);
            if (!finite(origin) || !finite(normal)
                    || normal.lengthSquared() < 1.0e-18) {
                throw new IllegalArgumentException("cut plane must be finite with a non-zero normal");
            }
            normal.normalize();
        }

        public double signedDistance(Vector3dc voxelPoint) {
            return signedDistance(voxelPoint.x(), voxelPoint.y(), voxelPoint.z());
        }

        public double signedDistance(double x, double y, double z) {
            return (x - origin.x) * normal.x
                    + (y - origin.y) * normal.y
                    + (z - origin.z) * normal.z;
        }

        public boolean keeps(double x, double y, double z) {
            final double d = (x - origin.x) * normal.x
                    + (y - origin.y) * normal.y
                    + (z - origin.z) * normal.z;
            return keepPositive ? d >= 0.0 : d <= 0.0;
        }

        public boolean keeps(Vector3dc point) {
            return keeps(point.x(), point.y(), point.z());
        }

        /**
         * True when the plane passes through the interior of the unit voxel
         * cube. A plane lying exactly on a cell face does not cut that cell.
         */
        public boolean cutsCell(int x, int y, int z) {
            final double eps = 1.0e-7;
            boolean positive = false;
            boolean negative = false;
            for (int corner = 0; corner < 8; corner++) {
                final double cx = x + ((corner & 1) == 0 ? 0.0 : 1.0);
                final double cy = y + ((corner & 2) == 0 ? 0.0 : 1.0);
                final double cz = z + ((corner & 4) == 0 ? 0.0 : 1.0);
                final double d = (cx - origin.x) * normal.x
                        + (cy - origin.y) * normal.y
                        + (cz - origin.z) * normal.z;
                if (d > eps) {
                    positive = true;
                }
                if (d < -eps) {
                    negative = true;
                }
            }
            return positive && negative;
        }

        /** The same plane with the other side kept. */
        public HalfSpace opposite() {
            return new HalfSpace(origin, normal, !keepPositive);
        }
    }

    private final List<HalfSpace> halfSpaces;

    public StructureCut(Vector3d origin, Vector3d normal, boolean keepPositive) {
        this(List.of(new HalfSpace(origin, normal, keepPositive)));
    }

    public StructureCut(List<HalfSpace> halfSpaces) {
        if (halfSpaces == null) {
            throw new IllegalArgumentException("cut half-spaces must not be null");
        }
        final List<HalfSpace> copy = new ArrayList<>(halfSpaces.size());
        for (HalfSpace space : halfSpaces) {
            if (space == null) {
                throw new IllegalArgumentException("cut half-spaces must not contain null");
            }
            copy.add(space);
        }
        this.halfSpaces = Collections.unmodifiableList(copy);
    }

    public static StructureCut of(HalfSpace... spaces) {
        return new StructureCut(List.of(spaces));
    }

    /** The ordered half-spaces of this cut. */
    public List<HalfSpace> halfSpaces() {
        return halfSpaces;
    }

    public int size() {
        return halfSpaces.size();
    }

    public HalfSpace halfSpace(int index) {
        return halfSpaces.get(index);
    }

    /** The half-space of the most recent cut, or {@code null} for an empty cut. */
    public HalfSpace latest() {
        return halfSpaces.isEmpty() ? null : halfSpaces.get(halfSpaces.size() - 1);
    }

    public boolean isEmpty() {
        return halfSpaces.isEmpty();
    }

    /**
     * Appends one more half-space clip. The returned cut keeps the
     * intersection of this cut's region and the new half-space.
     */
    public StructureCut with(HalfSpace space) {
        if (space == null) {
            throw new IllegalArgumentException("half-space must not be null");
        }
        final List<HalfSpace> next = new ArrayList<>(halfSpaces.size() + 1);
        next.addAll(halfSpaces);
        next.add(space);
        return new StructureCut(next);
    }

    /**
     * The same cut with the most recent half-space flipped. This is the other
     * piece of a cut: it keeps everything the parent kept minus the newest
     * half-space.
     */
    public StructureCut opposite() {
        if (halfSpaces.isEmpty()) {
            return this;
        }
        final List<HalfSpace> next = new ArrayList<>(halfSpaces);
        next.set(next.size() - 1, next.get(next.size() - 1).opposite());
        return new StructureCut(next);
    }

    /** True when every half-space of this cut keeps the point. */
    public boolean keeps(double x, double y, double z) {
        for (HalfSpace space : halfSpaces) {
            if (!space.keeps(x, y, z)) {
                return false;
            }
        }
        return true;
    }

    public boolean keeps(Vector3dc point) {
        return keeps(point.x(), point.y(), point.z());
    }

    /**
     * True when any half-space of this cut passes through the interior of the
     * given voxel cell.
     */
    public boolean cutsCell(int x, int y, int z) {
        for (HalfSpace space : halfSpaces) {
            if (space.cutsCell(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /**
     * True when the whole unit cell lies inside the kept region.
     */
    public boolean keepsCell(int x, int y, int z) {
        for (HalfSpace space : halfSpaces) {
            if (space.cutsCell(x, y, z)) {
                return false;
            }
            if (!cellOnKeptSide(space, x, y, z)) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when the whole unit cell lies outside the kept region, so the piece
     * has no geometry in that cell at all.
     */
    public boolean rejectsCell(int x, int y, int z) {
        for (HalfSpace space : halfSpaces) {
            if (!cellOnKeptSide(space, x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** True when the cell has geometry inside the kept region. */
    public boolean intersectsKeptRegion(int x, int y, int z) {
        return !rejectsCell(x, y, z);
    }

    private static boolean cellOnKeptSide(HalfSpace space, int x, int y, int z) {
        final double eps = 1.0e-7;
        boolean positive = false;
        boolean negative = false;
        for (int corner = 0; corner < 8; corner++) {
            final double cx = x + ((corner & 1) == 0 ? 0.0 : 1.0);
            final double cy = y + ((corner & 2) == 0 ? 0.0 : 1.0);
            final double cz = z + ((corner & 4) == 0 ? 0.0 : 1.0);
            final double d = space.signedDistance(cx, cy, cz);
            if (d > eps) {
                positive = true;
            }
            if (d < -eps) {
                negative = true;
            }
        }
        // The cell is fully on one side when the corners agree.
        if (positive && !negative) {
            return space.keepPositive();
        }
        if (negative && !positive) {
            return !space.keepPositive();
        }
        // The plane passes through the cell: it is not fully on either side.
        return true;
    }

    /**
     * Deterministic single ownership of a cell that a cut plane passes
     * through.
     *
     * <p>A cut cell has no unambiguous block logic: its half is on each side
     * of the plane. The pieces of a cut therefore agree on one owner per
     * cell, so a block entity, a scheduled tick or a moving block is never
     * simulated twice. The rule is the cell centre: the positive side of a
     * plane owns a cell whose centre lies exactly on that plane, and the
     * negative side never does. The two pieces of a cut are complementary
     * under this rule, so exactly one of them owns every cell.</p>
     *
     * @return whether this piece owns the block logic of the cell
     */
    public boolean ownsCell(int x, int y, int z) {
        final double cx = x + 0.5;
        final double cy = y + 0.5;
        final double cz = z + 0.5;
        for (HalfSpace space : halfSpaces) {
            final double d = space.signedDistance(cx, cy, cz);
            if (space.keepPositive() ? d < 0.0 : d >= 0.0) {
                return false;
            }
        }
        return true;
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        return other instanceof StructureCut cut && halfSpaces.equals(cut.halfSpaces);
    }

    @Override
    public int hashCode() {
        return halfSpaces.hashCode();
    }

    @Override
    public String toString() {
        return "StructureCut" + halfSpaces;
    }

    private static boolean finite(Vector3dc v) {
        return Double.isFinite(v.x()) && Double.isFinite(v.y()) && Double.isFinite(v.z());
    }
}
