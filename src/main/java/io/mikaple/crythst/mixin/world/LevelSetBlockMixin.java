package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayDeque;

/**
 * Observes successful direct block-state changes through {@code Level#setBlock}.
 *
 * <p>The injection runs at RETURN so failed placements (invalid bounds, debug
 * levels, no state change) are not recorded. Only server levels are passed to
 * the recorder; client-side level mutation stays untouched.</p>
 */
@Mixin(Level.class)
public abstract class LevelSetBlockMixin {
    private static final ThreadLocal<ArrayDeque<BlockState>> OLD_STATES =
            ThreadLocal.withInitial(ArrayDeque::new);

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("HEAD"))
    private void crythst$captureOldState(BlockPos pos, BlockState state, int flags,
                                         int recursionLeft,
                                         CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof ServerLevel level) {
            OLD_STATES.get().push(level.getBlockState(pos));
        }
    }

    @Inject(method = "setBlock(Lnet/minecraft/core/BlockPos;"
            + "Lnet/minecraft/world/level/block/state/BlockState;II)Z",
            at = @At("RETURN"))
    private void crythst$recordSetBlock(BlockPos pos, BlockState state, int flags,
                                        int recursionLeft,
                                        CallbackInfoReturnable<Boolean> callback) {
        if (!((Object) this instanceof ServerLevel level)) {
            return;
        }
        final ArrayDeque<BlockState> stack = OLD_STATES.get();
        final BlockState oldState = stack.isEmpty() ? null : stack.pop();
        if (!Boolean.TRUE.equals(callback.getReturnValue())) {
            return;
        }
        SubtickEvents.recordSetBlock(level, pos, oldState, state, flags);
    }
}
