package io.mikaple.crythst.mixin.client.region;

import com.llamalad7.mixinextras.sugar.Local;
import io.mikaple.crythst.client.region.ClientRegionAnimationClock;
import io.mikaple.crythst.client.region.ClientRegionTickCache;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderDispatcher;
import net.minecraft.client.renderer.blockentity.state.BellRenderState;
import net.minecraft.client.renderer.blockentity.state.BlockEntityRenderState;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;
import net.minecraft.world.level.block.entity.BellBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Freezes/adjusts the small set of block-entity render states whose animation
 * time is a plain field.
 *
 * <p>Most block entities tick their own animation fields, so the client ticker
 * guard in {@code ClientLevelShouldTickBlocksAtMixin} is sufficient. Bell is
 * special because its render state adds the frame partial tick to a field that
 * would otherwise wobble inside a frozen tick; this hook removes that wobble
 * and lets the region clock drive the swing when the region is slowed/sped.</p>
 */
@Mixin(BlockEntityRenderDispatcher.class)
public abstract class BlockEntityRenderDispatcherRegionMixin {
    private static final String EXTRACT =
            "tryExtractRenderState(Lnet/minecraft/world/level/block/entity/BlockEntity;"
                    + "FLnet/minecraft/client/renderer/feature/ModelFeatureRenderer$CrumblingOverlay;"
                    + "Z)Lnet/minecraft/client/renderer/blockentity/state/BlockEntityRenderState;";

    /**
     * Freezes the per-frame interpolation for block entities on a skipped tick.
     * A frozen/suspended BE ticker does not advance its own animation state, but
     * vanilla still passes a new partial tick into the renderer every frame.
     * Holding it at zero removes the resulting wobble without touching normal
     * ticks.
     */
    @ModifyVariable(method = EXTRACT, at = @At("HEAD"), argsOnly = true, index = 2)
    private float crythst$freezePartialTick(float partialTicks,
                                            @Local(argsOnly = true) BlockEntity blockEntity) {
        if (blockEntity == null || blockEntity.getLevel() == null) {
            return partialTicks;
        }
        final net.minecraft.world.level.Level level = blockEntity.getLevel();
        final net.minecraft.core.BlockPos pos = blockEntity.getBlockPos();
        return ClientRegionTickCache.INSTANCE.shouldTickAt(level,
                pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                level.getGameTime()) ? partialTicks : 0.0F;
    }

    @Inject(method = EXTRACT,
            at = @At("RETURN"))
    private void crythst$applyRegionAnimation(BlockEntity blockEntity, float partialTicks,
                                              ModelFeatureRenderer.CrumblingOverlay breakProgress,
                                              boolean isGloballyRendered,
                                              CallbackInfoReturnable<BlockEntityRenderState> callback) {
        final BlockEntityRenderState state = callback.getReturnValue();
        if (!(state instanceof BellRenderState bell)
                || !(blockEntity instanceof BellBlockEntity bellEntity)
                || blockEntity.getLevel() == null) {
            return;
        }
        final ClientRegionAnimationClock clock = ClientRegionAnimationClock.at(
                blockEntity.getLevel(),
                blockEntity.getBlockPos().getX() + 0.5,
                blockEntity.getBlockPos().getY() + 0.5,
                blockEntity.getBlockPos().getZ() + 0.5);
        if (clock == null) {
            return;
        }
        if (clock.frozen()) {
            // The ticker is already skipped; keep the swing time constant
            // instead of oscillating with the render partial tick.
            bell.ticks = bellEntity.ticks;
        } else if (Math.abs(clock.animationScaleAt(blockEntity.getLevel().getGameTime()) - 1.0)
                > 1.0e-6) {
            bell.ticks = (float) clock.animationTicks(blockEntity.getLevel(), partialTicks);
        }
    }
}
