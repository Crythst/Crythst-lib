package io.mikaple.crythst.client.region;

import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.integration.minecraft.RegionGlassMarker;
import io.mikaple.crythst.network.region.RegionTickState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.List;

/**
 * World-space diagnostic overlay for region sub-tick micro timing.
 *
 * <p>Draws the bounds of every region whose server state has micro timing
 * enabled. The outline colour is keyed by the current micro step, so a region
 * advancing through its order is easy to follow. When the region's {@code due}
 * list contains {@code "entity"}, non-player entities inside the bounds get a
 * translucent box. A billboard label at the region centre shows the name,
 * step/sub-step counters, the due list and the last micro action.</p>
 *
 * <p>Diagnostic only: nothing here changes world or entity state. The overlay
 * early-outs with a single scan when no region has micro timing enabled.</p>
 */
public final class RegionMicroOverlay implements DebugRenderer.SimpleDebugRenderer {
    private static final float STROKE_WIDTH = 1.5F;
    private static final double ENTITY_INFLATE = 0.02;
    private static final int MAX_LAST_CHARS = 48;

    /** Step-keyed outline colours; bright and easy to distinguish. */
    private static final int[] STEP_COLORS = {
            0xFF59D9FF, 0xFF8CFF8C, 0xFFFFD27A, 0xFFFF8A8A, 0xFFD08CFF, 0xFFFFFFFF
    };

    @Override
    public void emitGizmos(double cameraX, double cameraY, double cameraZ,
                           DebugValueAccess debugValueAccess, Frustum frustum,
                           float partialTicks) {
        final Minecraft minecraft = Minecraft.getInstance();
        if (minecraft == null || minecraft.level == null) {
            return;
        }
        final List<RegionTickState> states = ClientRegionTickCache.INSTANCE.snapshot();
        boolean anyMicro = false;
        for (RegionTickState state : states) {
            if (state.microEnabled()) {
                anyMicro = true;
                break;
            }
        }
        if (!anyMicro) {
            return;
        }

        final ClientLevel level = minecraft.level;
        for (RegionTickState state : states) {
            if (!state.microEnabled()) {
                continue;
            }
            final int color = colorForStep(state.microStep());
            final AABB outline = boundsBox(state, level);
            if (frustum != null && !frustum.isVisible(outline)) {
                continue;
            }
            Gizmos.cuboid(outline, GizmoStyle.stroke(color, STROKE_WIDTH));

            if (dueContains(state, "entity")) {
                drawEntityBoxes(level, state, color, frustum);
            }

            final Vec3 centre = new Vec3(
                    (state.bounds().west() + state.bounds().east() + 1.0) * 0.5,
                    labelY(state, cameraY),
                    (state.bounds().north() + state.bounds().south() + 1.0) * 0.5);
            Gizmos.billboardText(label(state), centre,
                    TextGizmo.Style.forColorAndCentered(0xFFFFFF).withScale(0.7F));
        }
    }

    private static void drawEntityBoxes(ClientLevel level, RegionTickState state, int color,
                                        Frustum frustum) {
        final int fill = (0x40 << 24) | (color & 0x00FF_FFFF);
        for (Entity entity : level.entitiesForRendering()) {
            if (entity instanceof Player || entity instanceof Display
                    || RegionGlassMarker.isMarker(entity)) {
                continue;
            }
            final int x = floor(entity.getX());
            final int y = floor(entity.getY());
            final int z = floor(entity.getZ());
            if (!state.contains(x, y, z)) {
                continue;
            }
            AABB box = entity.getBoundingBox();
            if (box.getXsize() < 1.0e-4 || box.getYsize() < 1.0e-4
                    || box.getZsize() < 1.0e-4) {
                box = new AABB(entity.blockPosition()).inflate(ENTITY_INFLATE);
            } else {
                box = box.inflate(ENTITY_INFLATE);
            }
            if (frustum != null && !frustum.isVisible(box)) {
                continue;
            }
            Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color, 1.0F, fill));
        }
    }

    /**
     * Region bounds as a drawable AABB. Regions without a Y range use the
     * level's full build height so the outline is still meaningful.
     */
    private static AABB boundsBox(RegionTickState state, Level level) {
        final RegionBounds bounds = state.bounds();
        final double minY;
        final double maxY;
        if (bounds.hasYRange()) {
            minY = bounds.minY();
            maxY = bounds.maxY() + 1.0;
        } else {
            minY = level.getMinY();
            maxY = level.getMaxY() + 1.0;
        }
        return new AABB(bounds.west(), minY, bounds.north(),
                bounds.east() + 1.0, maxY, bounds.south() + 1.0);
    }

    private static double labelY(RegionTickState state, double fallbackCentreY) {
        final RegionBounds bounds = state.bounds();
        if (bounds.hasYRange()) {
            return (bounds.minY() + bounds.maxY() + 1.0) * 0.5;
        }
        return fallbackCentreY;
    }

    private static String label(RegionTickState state) {
        final StringBuilder text = new StringBuilder();
        text.append(state.name()).append('\n');
        text.append("step ").append(state.microStep())
                .append('/').append(state.microSubSteps());
        final List<String> due = state.microDue();
        if (due != null && !due.isEmpty()) {
            text.append("  due ").append(String.join(",", due));
        }
        final String last = state.microLast();
        if (last != null && !last.isBlank()) {
            text.append('\n').append("last ").append(truncate(last, MAX_LAST_CHARS));
        }
        return text.toString();
    }

    private static boolean dueContains(RegionTickState state, String entry) {
        final List<String> due = state.microDue();
        return due != null && due.contains(entry);
    }

    private static String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, Math.max(0, max - 3)) + "...";
    }

    private static int colorForStep(int step) {
        return STEP_COLORS[Math.floorMod(step, STEP_COLORS.length)];
    }

    private static int floor(double value) {
        if (value <= Integer.MIN_VALUE) {
            return Integer.MIN_VALUE;
        }
        if (value >= Integer.MAX_VALUE) {
            return Integer.MAX_VALUE;
        }
        return (int) Math.floor(value);
    }
}
