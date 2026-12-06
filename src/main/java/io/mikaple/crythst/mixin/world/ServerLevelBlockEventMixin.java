package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockEventData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Observes block events when a server level actually drains its event queue.
 *
 * <p>{@code ServerLevel#blockEvent} only enqueues a {@link BlockEventData};
 * the real dispatch happens in {@code doBlockEvent}. The sibling
 * {@link LevelBlockEventMixin} still covers plain {@code Level} users, but the
 * server path needs this narrower hook.</p>
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelBlockEventMixin {
    @Inject(method = "doBlockEvent", at = @At("HEAD"))
    private void crythst$recordBlockEvent(BlockEventData event,
                                          CallbackInfoReturnable<Boolean> callback) {
        BlockUpdateRecorder.recordBlockEvent((ServerLevel) (Object) this,
                event.pos(), event.block(), event.paramA(), event.paramB());
    }
}
