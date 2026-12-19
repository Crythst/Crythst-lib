package io.mikaple.crythst.client.subtick;

import io.mikaple.crythst.network.subtick.SubtickPayloads;
import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.debug.DebugRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.gizmos.GizmoStyle;
import net.minecraft.gizmos.Gizmos;
import net.minecraft.gizmos.TextGizmo;
import net.minecraft.util.debug.DebugValueAccess;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * World-space preview of pending scheduled block and fluid ticks.
 */
public final class ScheduledTickOverlay implements DebugRenderer.SimpleDebugRenderer {
    private static final double INFLATE = 0.02;
    private static final float NEXT_STROKE = 2.0F;
    private static final float NORMAL_STROKE = 1.0F;
    private static final float LABEL_SCALE = 0.62F;
    private static final int NORMAL_LABEL_COLOR = 0xC8C8C8;

    private static final int BLOCK_NEXT = 0xFFFFD180;
    private static final int BLOCK_DIM = 0xFF8C6A32;
    private static final int FLUID_NEXT = 0xFF80DEEA;
    private static final int FLUID_DIM = 0xFF2E7A86;

    private static final Comparator<SubtickPayloads.ScheduledTickView> ORDER =
            Comparator.comparingLong(SubtickPayloads.ScheduledTickView::triggerIn)
                    .thenComparingInt(SubtickPayloads.ScheduledTickView::priority)
                    .thenComparingLong(SubtickPayloads.ScheduledTickView::subOrder);

    @Override
    public void emitGizmos(double cameraX, double cameraY, double cameraZ,
                           DebugValueAccess debugValueAccess, Frustum frustum,
                           float partialTicks) {
        if (!SubtickClientState.showScheduled()
                || !SubtickClientState.displayScheduledRegionFrozen()) {
            return;
        }
        final List<SubtickPayloads.ScheduledTickView> ticks =
                SubtickClientState.scheduledTicks();
        if (ticks.isEmpty()) {
            return;
        }

        final List<SubtickPayloads.ScheduledTickView> sorted = new ArrayList<>(ticks);
        sorted.sort(ORDER);
        for (int i = 0; i < sorted.size(); i++) {
            final SubtickPayloads.ScheduledTickView tick = sorted.get(i);
            if (tick.pos() == null) {
                continue;
            }
            final AABB box = new AABB(tick.pos()).inflate(INFLATE);
            if (frustum != null && !frustum.isVisible(box)) {
                continue;
            }
            final boolean next = i == 0;
            final int color = colorFor(tick, next);
            final int fillAlpha = next ? 0x50 : 0x20;
            final int fill = (fillAlpha << 24) | (color & 0x00FF_FFFF);
            Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color,
                    next ? NEXT_STROKE : NORMAL_STROKE, fill));

            final Vec3 labelPos = new Vec3(tick.pos().getX() + 0.5,
                    tick.pos().getY() + 1.2, tick.pos().getZ() + 0.5);
            Gizmos.billboardText(label(tick), labelPos,
                    TextGizmo.Style.forColorAndCentered(next ? 0xFFFFFF : NORMAL_LABEL_COLOR)
                            .withScale(next ? LABEL_SCALE + 0.06F : LABEL_SCALE));
        }
    }

    private static int colorFor(SubtickPayloads.ScheduledTickView tick, boolean next) {
        if (tick.fluid()) {
            return next ? FLUID_NEXT : FLUID_DIM;
        }
        return next ? BLOCK_NEXT : BLOCK_DIM;
    }

    private static String label(SubtickPayloads.ScheduledTickView tick) {
        final String kind = tick.fluid() ? "fluid" : "block";
        final String type = tick.type();
        final String extra = type == null || type.isBlank() || type.equals(kind)
                ? "" : " " + type;
        return kind + extra
                + " in " + tick.triggerIn() + "t"
                + " p" + tick.priority()
                + " s" + tick.subOrder();
    }
}
