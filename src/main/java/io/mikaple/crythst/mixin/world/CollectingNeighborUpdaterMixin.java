package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.subtick.PendingNeighborUpdate;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.redstone.CollectingNeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes neighbour and shape updates in vanilla execution order.
 *
 * <p>Injection is at HEAD of the public {@code NeighborUpdater} entry points,
 * which is the order in which a block change requests updates. The recorder is
 * passive: it never cancels, reorders or otherwise alters the call.</p>
 */
@Mixin(CollectingNeighborUpdater.class)
public abstract class CollectingNeighborUpdaterMixin {
    @Shadow
    @Final
    private Level level;

    @Inject(method = "neighborChanged(Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/Block;"
            + "Lnet/minecraft/world/level/redstone/Orientation;)V",
            at = @At("HEAD"), cancellable = true)
    private void crythst$recordNeighbor(BlockPos pos, Block block,
                                        Orientation orientation, CallbackInfo callback) {
        if (SubtickEvents.capturePendingUpdate(level,
                PendingNeighborUpdate.neighbor(pos, block, orientation))) {
            callback.cancel();
            return;
        }
        SubtickEvents.record(level, SubtickKind.NEIGHBOR, pos, null, block,
                SubtickKind.NEIGHBOR.phaseId(), 0,
                "orientation=" + orientation + " target=" + level.getBlockState(pos));
    }

    @Inject(method = "neighborChanged(Lnet/minecraft/world/level/block/state/BlockState;"
            + "Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/Block;"
            + "Lnet/minecraft/world/level/redstone/Orientation;Z)V",
            at = @At("HEAD"), cancellable = true)
    private void crythst$recordNeighborState(BlockState state, BlockPos pos, Block block,
                                             Orientation orientation, boolean movedByPiston,
                                             CallbackInfo callback) {
        if (SubtickEvents.capturePendingUpdate(level,
                PendingNeighborUpdate.neighbor(state, pos, block, orientation, movedByPiston))) {
            callback.cancel();
            return;
        }
        SubtickEvents.record(level, SubtickKind.NEIGHBOR, pos, null, block,
                SubtickKind.NEIGHBOR.phaseId(), 0,
                "orientation=" + orientation + " movedByPiston=" + movedByPiston
                        + " target=" + level.getBlockState(pos));
    }

    @Inject(method = "updateNeighborsAtExceptFromFacing", at = @At("HEAD"), cancellable = true)
    private void crythst$recordMultiNeighbor(BlockPos pos, Block block, Direction skipDirection,
                                             Orientation orientation, CallbackInfo callback) {
        if (SubtickEvents.capturePendingUpdate(level,
                PendingNeighborUpdate.multi(pos, block, orientation, skipDirection))) {
            callback.cancel();
            return;
        }
    }

    @Inject(method = "shapeUpdate", at = @At("HEAD"), cancellable = true)
    private void crythst$recordShape(Direction direction, BlockState state, BlockPos pos,
                                     BlockPos neighborPos, int flags, int depth,
                                     CallbackInfo callback) {
        if (SubtickEvents.capturePendingUpdate(level,
                PendingNeighborUpdate.shape(direction, state, pos, neighborPos, flags, depth))) {
            callback.cancel();
            return;
        }
        SubtickEvents.record(level, SubtickKind.SHAPE, pos, neighborPos,
                state.getBlock(), SubtickKind.SHAPE.phaseId(), depth,
                "flags=" + flags + " direction=" + direction
                        + " neighbor=" + state + " target=" + level.getBlockState(pos));
    }
}
