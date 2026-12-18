package io.mikaple.crythst.integration.minecraft.world.subtick;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;

import java.util.Objects;

/**
 * One deferred neighbour or shape update captured while a subtick update is
 * being executed. Executing it later through vanilla's {@code NeighborUpdater}
 * entry points keeps the exact vanilla update logic while allowing the manager
 * to advance one update at a time.
 */
public record PendingNeighborUpdate(Kind kind, BlockPos pos, BlockPos source,
                                    Block block, BlockState state,
                                    Orientation orientation, Direction direction,
                                    boolean movedByPiston, int flags, int depth,
                                    int index) {
    public enum Kind {
        NEIGHBOR_SIMPLE,
        NEIGHBOR_FULL,
        SHAPE,
        MULTI_NEIGHBOR
    }

    public PendingNeighborUpdate {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(pos, "pos");
    }

    public static PendingNeighborUpdate neighbor(BlockPos pos, Block block,
                                                  Orientation orientation) {
        return new PendingNeighborUpdate(Kind.NEIGHBOR_SIMPLE, pos.immutable(), null,
                block, null, orientation, null, false, 0, 0, 0);
    }

    public static PendingNeighborUpdate neighbor(BlockState state, BlockPos pos, Block block,
                                                  Orientation orientation, boolean movedByPiston) {
        return new PendingNeighborUpdate(Kind.NEIGHBOR_FULL, pos.immutable(), null,
                block, state, orientation, null, movedByPiston, 0, 0, 0);
    }

    public static PendingNeighborUpdate shape(Direction direction, BlockState neighborState,
                                               BlockPos pos, BlockPos neighborPos,
                                               int flags, int depth) {
        return new PendingNeighborUpdate(Kind.SHAPE, pos.immutable(), neighborPos.immutable(),
                neighborState.getBlock(), neighborState, null, direction, false, flags, depth, 0);
    }

    /** Corresponds to vanilla's {@code MultiNeighborUpdate}. */
    public static PendingNeighborUpdate multi(BlockPos sourcePos, Block block,
                                               Orientation orientation, Direction skipDirection) {
        int index = 0;
        if (NeighborUpdater.UPDATE_ORDER[index] == skipDirection) {
            index++;
        }
        return new PendingNeighborUpdate(Kind.MULTI_NEIGHBOR, sourcePos.immutable(), null,
                block, null, orientation, skipDirection, false, 0, 0, index);
    }

    public PendingNeighborUpdate withMultiProgress(int nextIndex, Orientation nextOrientation) {
        return new PendingNeighborUpdate(Kind.MULTI_NEIGHBOR, pos, source, block, state,
                nextOrientation, direction, movedByPiston, flags, depth, nextIndex);
    }

    public SubtickKind subtickKind() {
        return kind == Kind.SHAPE ? SubtickKind.SHAPE : SubtickKind.NEIGHBOR;
    }
}
