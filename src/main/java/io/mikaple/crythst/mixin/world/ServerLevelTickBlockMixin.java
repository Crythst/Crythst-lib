package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Delays scheduled block ticks while their region is frozen. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTickBlockMixin {
    @Inject(method = "tickBlock", at = @At("HEAD"), cancellable = true)
    private void crythst$delayFrozenBlock(BlockPos pos, Block block, CallbackInfo callback) {
        final ServerLevel level = (ServerLevel) (Object) this;
        if (!RegionTickHooks.isFrozen(level, pos)) {
            SubtickEvents.recordScheduled(level, SubtickKind.SCHEDULED_BLOCK,
                    pos, block);
            return;
        }
        final ScheduledTick<?> deferred = RegionTickHooks.currentScheduledTick();
        if (deferred != null && deferred.type() == block && deferred.pos().equals(pos)) {
            level.getBlockTicks().schedule(new ScheduledTick<>(block, pos,
                    deferred.triggerTick(), deferred.priority(), deferred.subTickOrder()));
        } else {
            level.getBlockTicks().schedule(new ScheduledTick<>(
                    block, pos, level.getGameTime(), TickPriority.NORMAL, 0L));
        }
        callback.cancel();
    }
}
