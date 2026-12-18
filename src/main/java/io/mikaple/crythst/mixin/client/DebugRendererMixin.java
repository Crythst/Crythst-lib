package io.mikaple.crythst.mixin.client;

import io.mikaple.crythst.client.subtick.SubtickClientState;
import io.mikaple.crythst.client.subtick.SubtickMarkerOverlay;
import io.mikaple.crythst.client.subtick.ScheduledTickOverlay;
import io.mikaple.crythst.client.region.ClientRegionTickCache;
import io.mikaple.crythst.integration.fabric.client.RegionGlassVisualizer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/** Adds Crythst core region/subtick overlays to the debug renderer list. */
@Mixin(DebugRenderer.class)
public abstract class DebugRendererMixin {
    @Shadow
    @Final
    private List<DebugRenderer.SimpleDebugRenderer> renderers;

    @Inject(method = "refreshRendererList", at = @At("TAIL"))
    private void crythst$addCoreRenderers(CallbackInfo ci) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }
        this.renderers.add(new RegionGlassVisualizer());
        this.renderers.add(new SubtickMarkerOverlay());
        this.renderers.add(new ScheduledTickOverlay());
    }

    @Inject(method = "emitGizmos", at = @At("HEAD"))
    private void crythst$ensureCoreRenderers(Frustum frustum, double cameraX,
                                             double cameraY, double cameraZ,
                                             float partialTicks, CallbackInfo ci) {
        if (ClientRegionTickCache.INSTANCE.hasVisualizedRegions()
                && !crythst$hasRenderer(RegionGlassVisualizer.class)) {
            this.renderers.add(new RegionGlassVisualizer());
        }
        if (!SubtickClientState.events().isEmpty()
                && !crythst$hasRenderer(SubtickMarkerOverlay.class)) {
            this.renderers.add(new SubtickMarkerOverlay());
        }
        if (SubtickClientState.showScheduled()
                && !SubtickClientState.scheduledTicks().isEmpty()
                && !crythst$hasRenderer(ScheduledTickOverlay.class)) {
            this.renderers.add(new ScheduledTickOverlay());
        }
    }

    private boolean crythst$hasRenderer(Class<?> type) {
        for (DebugRenderer.SimpleDebugRenderer renderer : this.renderers) {
            if (type.isInstance(renderer)) {
                return true;
            }
        }
        return false;
    }
}
