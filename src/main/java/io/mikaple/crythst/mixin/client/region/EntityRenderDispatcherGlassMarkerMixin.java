package io.mikaple.crythst.mixin.client.region;

import io.mikaple.crythst.integration.minecraft.RegionGlassMarker;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockMicroMarkerService;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Hides the server-spawned vanilla glass markers on Crythst clients.
 *
 * <p>Those entities exist so vanilla clients see a block. A Crythst client
 * already draws the same visuals through {@code RegionGlassVisualizer} and
 * {@code BlockMicroMarkerOverlay}, so rendering both would double the overlay
 * and show a hard 1x1x1 block instead of the smoother gizmo cube. Returning
 * {@code false} from {@code shouldRender} makes {@code LevelExtractor} skip the
 * entity before it allocates a render state, which is safer than returning a
 * null state.</p>
 */
@Mixin(EntityRenderDispatcher.class)
public abstract class EntityRenderDispatcherGlassMarkerMixin {
    @Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
    private void crythst$hideRegionGlassMarker(Entity entity, Frustum frustum,
                                               double cameraX, double cameraY, double cameraZ,
                                               float partialTicks,
                                               CallbackInfoReturnable<Boolean> callback) {
        if (RegionGlassMarker.isMarker(entity)
                || BlockMicroMarkerService.isMarker(entity)
                || BlockMicroMarkerService.isLabel(entity)) {
            callback.setReturnValue(false);
        }
    }
}
