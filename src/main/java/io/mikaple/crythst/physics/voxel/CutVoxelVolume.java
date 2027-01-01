package io.mikaple.crythst.physics.voxel;

import io.mikaple.crythst.integration.minecraft.StatefulVoxelVolume;
import io.mikaple.crythst.physics.material.PhysicsMaterial;
import io.mikaple.crythst.physics.structure.StructureCut;
import net.minecraft.world.level.block.state.BlockState;

import java.util.Objects;

/**
 * The part of a voxel volume that survives a cut.
 *
 * <p>A portal cut splits one structure into two pieces. Both pieces share the
 * original voxel grid, so the block logic of a cell that the cut passes
 * through would otherwise run twice. This view restricts the volume to the
 * cells a piece owns: cells that lie completely inside the kept region belong
 * to that piece, cells the cut passes through belong to the piece whose side
 * contains the cell centre, and cells outside the kept region belong to
 * neither.</p>
 *
 * <p>The rule is deterministic and complementary: exactly one of the two
 * pieces of a cut owns every cell, so a block entity, a scheduled tick or a
 * moving block is simulated once and only once.</p>
 */
public final class CutVoxelVolume implements StatefulVoxelVolume {
    private final VoxelVolume source;
    private final StructureCut cut;

    public CutVoxelVolume(VoxelVolume source, StructureCut cut) {
        this.source = Objects.requireNonNull(source, "source");
        this.cut = Objects.requireNonNull(cut, "cut");
    }

    /** The unrestricted volume this view was derived from. */
    public VoxelVolume source() {
        return source;
    }

    /** The cut that decides which cells this view owns. */
    public StructureCut cut() {
        return cut;
    }

    @Override
    public IntBounds3 bounds() {
        return source.bounds();
    }

    @Override
    public boolean isSolid(int x, int y, int z) {
        return source.isSolid(x, y, z) && owned(x, y, z);
    }

    /**
     * Whether this piece owns the block logic of the cell.
     *
     * <p>Cells that survive the cut completely belong to the piece that keeps
     * them. A cell the cut passes through belongs to the piece whose kept side
     * contains the cell centre; the other piece keeps the geometry but not the
     * block logic.</p>
     */
    public boolean owned(int x, int y, int z) {
        if (!cut.intersectsKeptRegion(x, y, z)) {
            return false;
        }
        if (cut.keepsCell(x, y, z)) {
            return true;
        }
        return cut.ownsCell(x, y, z);
    }

    @Override
    public double blockMass(int x, int y, int z) {
        return source.blockMass(x, y, z);
    }

    @Override
    public PhysicsMaterial blockMaterial(int x, int y, int z) {
        return source.blockMaterial(x, y, z);
    }

    @Override
    public BlockState blockState(int x, int y, int z) {
        if (!owned(x, y, z)) {
            return null;
        }
        return source instanceof StatefulVoxelVolume stateful ? stateful.blockState(x, y, z) : null;
    }

    @Override
    public long contentHash() {
        long hash = source.contentHash();
        for (StructureCut.HalfSpace space : cut.halfSpaces()) {
            hash = (hash ^ space.origin().hashCode()) * 0x100000001B3L;
            hash = (hash ^ space.normal().hashCode()) * 0x100000001B3L;
            hash = (hash ^ (space.keepPositive() ? 1L : 2L)) * 0x100000001B3L;
        }
        return hash;
    }

    @Override
    public boolean contentHashIncludesVisualState() {
        return source.contentHashIncludesVisualState();
    }
}
