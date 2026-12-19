package io.mikaple.crythst.client.subtick;

import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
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

import java.util.List;

/**
 * World-space overlay for the current live subtick snapshot.
 *
 * <p>Draws every event of the latest controlled step/tick with its update kind,
 * phase, sequence and detail label. The last event is highlighted; earlier
 * events of the same step form a dim trail. Server-spawned markers are hidden
 * on Crythst clients, so this overlay is the client-visible source of update
 * type information.</p>
 */
public final class SubtickMarkerOverlay implements DebugRenderer.SimpleDebugRenderer {
    private static final int MAX_TRAIL = 64;
    private static final double CURRENT_INFLATE = 0.03;
    private static final double TRAIL_INFLATE = 0.005;
    private static final float CURRENT_STROKE = 2.0F;
    private static final float TRAIL_STROKE = 1.0F;
    private static final float LABEL_SCALE = 0.62F;
    private static final int MAX_LABEL_CHARS = 128;

    private static final int[] KIND_COLORS = {
            0xFFFF8A8A, 0xFF8AF7FF, 0xFFFFD27A, 0xFF8CFF8C, 0xFFFFE66C,
            0xFFFFB86C, 0xFFFF6C9A, 0xFFB58CFF, 0xFF6CA8FF, 0xFF9AE6B4,
            0xFFB8F7C4
    };

    @Override
    public void emitGizmos(double cameraX, double cameraY, double cameraZ,
                           DebugValueAccess debugValueAccess, Frustum frustum,
                           float partialTicks) {
        if (!SubtickClientState.displayRegionFrozen()) {
            return;
        }
        final List<SubtickPayloads.Event> events = SubtickClientState.events();
        if (events.isEmpty()) {
            return;
        }
        final int start = Math.max(0, events.size() - MAX_TRAIL);
        final int lastIndex = events.size() - 1;
        for (int i = start; i < events.size(); i++) {
            final SubtickPayloads.Event event = events.get(i);
            if (event.pos() == null) {
                continue;
            }
            final boolean current = i == lastIndex;
            final AABB box = new AABB(event.pos())
                    .inflate(current ? CURRENT_INFLATE : TRAIL_INFLATE);
            if (frustum != null && !frustum.isVisible(box)) {
                continue;
            }
            final int color = colorFor(event);
            final int stroke = current ? color : ((0x80 << 24) | (color & 0x00FF_FFFF));
            final int fill = (current ? 0x50 : 0x18) << 24 | (color & 0x00FF_FFFF);
            Gizmos.cuboid(box, GizmoStyle.strokeAndFill(stroke,
                    current ? CURRENT_STROKE : TRAIL_STROKE, fill));
            Gizmos.billboardText(label(event), labelPos(event.pos()),
                    TextGizmo.Style.forColorAndCentered(current ? 0xFFFFFF : 0xC8C8C8)
                            .withScale(current ? LABEL_SCALE + 0.05F : LABEL_SCALE));
        }
    }

    private static Vec3 labelPos(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.25, pos.getZ() + 0.5);
    }

    private static String label(SubtickPayloads.Event event) {
        final StringBuilder text = new StringBuilder();
        text.append('#').append(event.sequence()).append(" t").append(event.tick());
        final String phase = event.phase();
        if (phase != null && !phase.isBlank()) {
            text.append(' ').append(phase);
        }
        text.append(' ').append(kindName(event.kind()));
        final String line = event.label();
        if (line != null && !line.isBlank()) {
            text.append(' ').append(line);
        }
        final String detail = event.detail();
        if (detail != null && !detail.isBlank()) {
            text.append(" | ").append(detail);
        }
        return truncate(text.toString(), MAX_LABEL_CHARS);
    }

    private static int colorFor(SubtickPayloads.Event event) {
        return 0xFF000000 | (KIND_COLORS[Math.floorMod(event.kind(), KIND_COLORS.length)]
                & 0x00FF_FFFF);
    }

    private static String kindName(int ordinal) {
        final SubtickKind[] values = SubtickKind.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal].id() : "kind" + ordinal;
    }

    private static String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, Math.max(0, max - 3)) + "...";
    }
}
