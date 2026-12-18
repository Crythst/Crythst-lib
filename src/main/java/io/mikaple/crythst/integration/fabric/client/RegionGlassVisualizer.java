package io.mikaple.crythst.integration.fabric.client;

import io.mikaple.crythst.client.region.ClientRegionTickCache;
import io.mikaple.crythst.integration.minecraft.RegionGlassMarker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.DyedItemColor;
import net.minecraft.world.phys.AABB;

import java.util.List;

/**
 * Draws every entity inside a visually-tracked region as a translucent colored
 * glass block.
 *
 * <p>The server toggles the overlay per region with
 * {@code /regiontick <region> visualize on}. The client only draws regions it
 * learned from the normal region tick-state sync, so no extra packet type or
 * per-entity traffic is needed. Each entity gets a stable color from its UUID,
 * making it easy to follow one entity across micro-steps.</p>
 *
 * <p>Vanilla clients cannot run this renderer, so the server also spawns
 * stained-glass {@code BlockDisplay} markers as normal entities. This client
 * hides those markers (see the entity-render mixin) and draws the smoother
 * gizmo cube instead, so a Crythst client never renders both at once.</p>
 *
 * <p>The overlay is diagnostic: it never changes entity state and never writes
 * blocks. Display entities, players and the vanilla marker entities are
 * skipped.</p>
 */
public final class RegionGlassVisualizer implements DebugRenderer.SimpleDebugRenderer {
    private static final double INFLATE = 0.02;
    private static final float STROKE_WIDTH = 1.5F;

    @Override
    public void emitGizmos(double cameraX, double cameraY, double cameraZ,
                           DebugValueAccess debugValueAccess, Frustum frustum,
                           float partialTicks) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        final ClientRegionTickCache cache = ClientRegionTickCache.INSTANCE;
        if (!cache.hasVisualizedRegions()) {
            return;
        }
        for (Entity entity : minecraft.level.entitiesForRendering()) {
            if (entity instanceof Display || entity instanceof Player
                    || RegionGlassMarker.isMarker(entity)) {
                continue;
            }
            if (!cache.isVisualizedAt(minecraft.level,
                    entity.getX(), entity.getY(), entity.getZ())) {
                continue;
            }
            if (frustum != null && !frustum.isVisible(entity.getBoundingBox())) {
                continue;
            }
            drawGlassBlock(entity);
        }
    }

    private static void drawGlassBlock(Entity entity) {
        AABB box = entity.getBoundingBox();
        if (box.getXsize() < 1.0e-4 || box.getYsize() < 1.0e-4 || box.getZsize() < 1.0e-4) {
            box = new AABB(entity.blockPosition()).inflate(INFLATE);
        } else {
            box = box.inflate(INFLATE);
        }
        final int rgb = DyedItemColor.applyDyes((DyedItemColor) null,
                List.of(RegionGlassMarker.color(entity.getUUID()))).rgb() & 0x00FF_FFFF;
        final int fill = (0x66 << 24) | (rgb & 0x00FF_FFFF);
        final int stroke = (0xFF << 24) | (rgb & 0x00FF_FFFF);
        Gizmos.cuboid(box, GizmoStyle.strokeAndFill(stroke, STROKE_WIDTH, fill));
    }
}
