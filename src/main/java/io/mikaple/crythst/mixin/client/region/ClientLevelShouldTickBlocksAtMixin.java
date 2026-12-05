package io.mikaple.crythst.mixin.client.region;

import io.mikaple.crythst.client.region.ClientRegionTickCache;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Freezes client-side block-entity tickers in frozen regions.
 *
 * <p>The common server mixin already handles {@code ServerLevel}; this
 * client-only mixin covers {@link ClientLevel}. When no region applies the
 * injected path does a single empty-map scan and returns vanilla's value.</p>
 */
@Mixin(Level.class)
public abstract class ClientLevelShouldTickBlocksAtMixin {
    @Inject(method = "shouldTickBlocksAt(Lnet/minecraft/core/BlockPos;)Z",
            at = @At("HEAD"), cancellable = true)
    private void crythst$skipFrozenBlockEntity(BlockPos pos,
                                               CallbackInfoReturnable<Boolean> callback) {
        if ((Object) this instanceof ClientLevel level
                && !ClientRegionTickCache.INSTANCE.shouldTickAt(level,
                pos.getX(), pos.getY(), pos.getZ(), level.getGameTime())) {
            callback.setReturnValue(false);
        }
    }
}
