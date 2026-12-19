package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ticks.LevelTicks;
import net.minecraft.world.ticks.ScheduledTick;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.Queue;
import java.util.function.BiConsumer;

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
        final ServerLevel level = SubtickEvents.levelFor((LevelTicks<?>) (Object) this);
        if (level != null) {
            SubtickEvents.recordScheduledEnqueue(level, tick);
        }
    }

    @Redirect(method = "runCollectedTicks",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/Queue;poll()Ljava/lang/Object;"))
    private Object crythst$captureCollectedTick(Queue<ScheduledTick<?>> queue) {
        final ScheduledTick<?> tick = queue.poll();
        RegionTickHooks.enterScheduledTick(tick);
        return tick;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Redirect(method = "runCollectedTicks",
            at = @At(value = "INVOKE",
                    target = "Ljava/util/function/BiConsumer;accept(Ljava/lang/Object;Ljava/lang/Object;)V"))
    private void crythst$dispatchCollectedTick(BiConsumer output, Object pos, Object type) {
        try {
            output.accept(pos, type);
        } finally {
            RegionTickHooks.exitScheduledTick();
        }
    }
}
