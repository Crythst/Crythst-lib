package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.ticks.ScheduledTick;
import net.minecraft.world.ticks.TickPriority;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Delays scheduled fluid ticks while their region is frozen. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTickFluidMixin {
    @Inject(method = "tickFluid", at = @At("HEAD"), cancellable = true)
    private void crythst$delayFrozenFluid(BlockPos pos, Fluid fluid, CallbackInfo callback) {
        final ServerLevel level = (ServerLevel) (Object) this;
        if (!RegionTickHooks.isFrozen(level, pos)) {
            SubtickEvents.recordScheduled(level, SubtickKind.SCHEDULED_FLUID,
                    pos, fluid);
            return;
        }
        final ScheduledTick<?> deferred = RegionTickHooks.currentScheduledTick();
        if (deferred != null && deferred.type() == fluid && deferred.pos().equals(pos)) {
            level.getFluidTicks().schedule(new ScheduledTick<>(fluid, pos,
                    deferred.triggerTick(), deferred.priority(), deferred.subTickOrder()));
        } else {
            level.getFluidTicks().schedule(new ScheduledTick<>(
                    fluid, pos, level.getGameTime(), TickPriority.NORMAL, 0L));
        }
        callback.cancel();
    }
}
