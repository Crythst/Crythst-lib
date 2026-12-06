package io.mikaple.crythst.mixin.client;

import io.mikaple.crythst.client.blockmicro.BlockMicroClientState;
import io.mikaple.crythst.client.blockmicro.BlockMicroMarkerOverlay;
import io.mikaple.crythst.client.blockmicro.ScheduledTickOverlay;
import io.mikaple.crythst.client.region.ClientRegionTickCache;
import io.mikaple.crythst.client.region.RegionMicroOverlay;
import io.mikaple.crythst.integration.fabric.client.CrythstDebugEntries;
import io.mikaple.crythst.integration.fabric.client.CrythstPhysicsDebugRenderer;
import io.mikaple.crythst.integration.fabric.client.PlayerObbDebugRenderer;
import io.mikaple.crythst.integration.fabric.client.RegionGlassVisualizer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.debug.DebugScreenEntries;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.List;

/**
 * Adds the Crythst physics overlay to vanilla's active debug renderer list
 * when its F3 + F6 entry is enabled.
 */
@Mixin(DebugRenderer.class)
public abstract class DebugRendererMixin {
    @Shadow
    @Final
    private List<DebugRenderer.SimpleDebugRenderer> renderers;

    @Inject(method = "refreshRendererList", at = @At("TAIL"))
    private void crythst$addPhysicsRenderer(CallbackInfo ci) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null) {
            return;
        }
        // Always present: the overlay early-outs cheaply unless a region has
        // visualization enabled by command, which happens after the renderer
        // list was built.
        this.renderers.add(new RegionGlassVisualizer());
        // Always present: the micro overlay early-outs unless the synced state
        // says a region has micro timing enabled, which may change later.
        this.renderers.add(new RegionMicroOverlay());
        // Always present: both block-micro overlays early-out cheaply until a
        // timeline or scheduled-tick snapshot arrives from the server.
        this.renderers.add(new BlockMicroMarkerOverlay());
        this.renderers.add(new ScheduledTickOverlay());
        if (minecraft.debugEntries.isCurrentlyEnabled(DebugScreenEntries.ENTITY_HITBOXES)) {
            this.renderers.add(new PlayerObbDebugRenderer());
        }
        if (CrythstDebugEntries.anyRendererEnabled(minecraft.debugEntries)) {
            this.renderers.add(new CrythstPhysicsDebugRenderer());
        }
    }

    /**
     * Ensures the command-driven glass overlay is present even if the debug
     * entry version never changed after the client joined a world.
     */
    @Inject(method = "emitGizmos", at = @At("HEAD"))
    private void crythst$ensureGlassVisualizer(Frustum frustum, double cameraX,
                                               double cameraY, double cameraZ,
                                               float partialTicks, CallbackInfo ci) {
        if (ClientRegionTickCache.INSTANCE.hasVisualizedRegions()
                && !crythst$hasRenderer(RegionGlassVisualizer.class)) {
            this.renderers.add(new RegionGlassVisualizer());
        }
        if (ClientRegionTickCache.INSTANCE.hasMicroRegions()
                && !crythst$hasRenderer(RegionMicroOverlay.class)) {
            this.renderers.add(new RegionMicroOverlay());
        }
        if (!BlockMicroClientState.rows().isEmpty()
                && !crythst$hasRenderer(BlockMicroMarkerOverlay.class)) {
            this.renderers.add(new BlockMicroMarkerOverlay());
        }
        if (BlockMicroClientState.showScheduled()
                && !BlockMicroClientState.scheduledTicks().isEmpty()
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
