package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.redstone.ExperimentalRedstoneUtils;
import net.minecraft.world.level.redstone.NeighborUpdater;
import net.minecraft.world.level.redstone.Orientation;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Records each direction of vanilla's MultiNeighborUpdate as a live event. */
@Mixin(targets = "net.minecraft.world.level.redstone.CollectingNeighborUpdater$MultiNeighborUpdate")
public abstract class MultiNeighborUpdateMixin {
    @Shadow
    @Final
    private BlockPos sourcePos;

    @Shadow
    @Final
    private Block sourceBlock;

    @Shadow
    private Orientation orientation;

    @Shadow
    @Final
    private Direction skipDirection;

    @Shadow
    private int idx;

    @Inject(method = "runNext(Lnet/minecraft/world/level/Level;)Z", at = @At("HEAD"))
    private void crythst$recordMultiNeighbor(Level level,
                                             CallbackInfoReturnable<Boolean> callback) {
        if (idx < 0 || idx >= NeighborUpdater.UPDATE_ORDER.length) {
            return;
        }
        final Direction direction = NeighborUpdater.UPDATE_ORDER[idx];
        Orientation effective = orientation;
        if (level.enabledFeatures().contains(FeatureFlags.REDSTONE_EXPERIMENTS)) {
            if (effective == null) {
                effective = ExperimentalRedstoneUtils.initialOrientation(level,
                        skipDirection == null ? null : skipDirection.getOpposite(), null);
            }
            effective = effective.withFront(direction);
        }
        final BlockPos target = sourcePos.relative(direction);
        SubtickEvents.record(level, SubtickKind.NEIGHBOR, target, sourcePos,
                sourceBlock, SubtickKind.NEIGHBOR.phaseId(), 0,
                "orientation=" + effective + " multi=true direction=" + direction
                        + " source=" + sourcePos.toShortString()
                        + " block=" + sourceBlock
                        + " target=" + level.getBlockState(target));
    }
}
