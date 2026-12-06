package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes scheduled block/fluid ticks entering a level's pending queues.
 *
 * <p>{@code LevelTicks} does not store its owning level, so the recorder's
 * identity map is consulted. Ticks queued before the map is populated are
 * simply ignored rather than attributed to the wrong dimension.</p>
 */
@Mixin(LevelTicks.class)
public abstract class LevelTicksMixin {
    @Inject(method = "schedule", at = @At("HEAD"))
    private void crythst$recordScheduledEnqueue(ScheduledTick<?> tick, CallbackInfo callback) {
        final ServerLevel level = BlockUpdateRecorder.levelFor((LevelTicks<?>) (Object) this);
        if (level != null) {
            BlockUpdateRecorder.recordScheduledEnqueue(level, tick);
        }
    }
}
