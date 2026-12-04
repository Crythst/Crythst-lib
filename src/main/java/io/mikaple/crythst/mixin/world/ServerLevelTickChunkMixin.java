package io.mikaple.crythst.mixin.world;

import io.mikaple.crythst.integration.minecraft.world.RegionTickHooks;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Stops vanilla random/precipitation chunk ticks inside frozen regions. */
@Mixin(ServerLevel.class)
public abstract class ServerLevelTickChunkMixin {
    @Inject(method = "tickChunk", at = @At("HEAD"), cancellable = true)
    private void crythst$skipFrozenChunk(LevelChunk chunk, int randomTickSpeed,
                                         CallbackInfo callback) {
        final ServerLevel level = (ServerLevel) (Object) this;
        if (RegionTickHooks.isFrozenChunk(level, chunk.getPos().x(), chunk.getPos().z())) {
            callback.cancel();
        }
    }
}
