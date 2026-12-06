package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateRecorder;
import net.minecraft.core.Holder;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Observes game events posted to a server level's game-event dispatcher.
 *
 * <p>{@code ServerLevel} has a single concrete dispatcher entry point, so the
 * hook is narrow and does not need to touch the convenience overloads on
 * {@code LevelAccessor}.</p>
 */
@Mixin(ServerLevel.class)
public abstract class ServerLevelGameEventMixin {
    @Inject(method = "gameEvent(Lnet/minecraft/core/Holder;"
            + "Lnet/minecraft/world/phys/Vec3;"
            + "Lnet/minecraft/world/level/gameevent/GameEvent$Context;)V",
            at = @At("HEAD"))
    private void crythst$recordGameEvent(Holder<GameEvent> event, Vec3 pos,
                                         GameEvent.Context context, CallbackInfo callback) {
        BlockUpdateRecorder.recordGameEvent((ServerLevel) (Object) this, event, pos);
    }
}
