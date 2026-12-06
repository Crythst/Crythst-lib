package io.mikaple.crythst.client.blockmicro;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateKind;
import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;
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
 * World-space marker for the timeline row under the server cursor.
 *
 * <p>The server also spawns stained-glass {@code BlockDisplay} shells so vanilla
 * clients see each step. A Crythst client hides those shells (see the entity
 * render dispatcher mixin) and draws a gizmo box plus a single-line billboard
 * label instead. The previous few rows are drawn as a dim trail so the
 * execution order stays visible.</p>
 *
 * <p>Diagnostic only and cheap when no timeline is loaded: a row-list check and
 * a cursor check happen before any gizmo work.</p>
 */
public final class BlockMicroMarkerOverlay implements DebugRenderer.SimpleDebugRenderer {
    private static final int MAX_TRAIL = 8;
    private static final double CURRENT_INFLATE = 0.03;
    private static final double TRAIL_INFLATE = 0.005;
    private static final float CURRENT_STROKE = 2.0F;
    private static final float TRAIL_STROKE = 1.0F;
    private static final float LABEL_SCALE = 0.7F;
    private static final int MAX_LABEL_CHARS = 104;

    /** Per-kind base colours, matching the screen palette where possible. */
    private static final int[] KIND_COLORS = {
            0xFFFF8A8A, 0xFF8AF7FF, 0xFFFFD27A, 0xFF8CFF8C
    };
    /** Phase tints blended over the kind colour so phases stay distinguishable. */
    private static final int[] PHASE_COLORS = {
            0xFF8CFF8C, 0xFFFFB86C, 0xFF6CA8FF, 0xFFFF6C9A, 0xFFFFE66C, 0xFFB58CFF
    };

    @Override
    public void emitGizmos(double cameraX, double cameraY, double cameraZ,
                           DebugValueAccess debugValueAccess, Frustum frustum,
                           float partialTicks) {
        final List<BlockMicroPayloads.Row> rows = BlockMicroClientState.rows();
        final int cursor = BlockMicroClientState.cursor();
        if (rows.isEmpty() || cursor < 0 || cursor >= rows.size()) {
            return;
        }

        final int trailStart = Math.max(0, cursor - MAX_TRAIL);
        for (int i = trailStart; i < cursor; i++) {
            final BlockMicroPayloads.Row row = rows.get(i);
            if (row.pos() == null) {
                continue;
            }
            final AABB box = new AABB(row.pos()).inflate(TRAIL_INFLATE);
            if (frustum != null && !frustum.isVisible(box)) {
                continue;
            }
            final int color = colorFor(row);
            final int stroke = (0x80 << 24) | (color & 0x00FF_FFFF);
            final int fill = (0x18 << 24) | (color & 0x00FF_FFFF);
            Gizmos.cuboid(box, GizmoStyle.strokeAndFill(stroke, TRAIL_STROKE, fill));
        }

        final BlockMicroPayloads.Row current = rows.get(cursor);
        if (current.pos() == null) {
            return;
        }
        final AABB box = new AABB(current.pos()).inflate(CURRENT_INFLATE);
        if (frustum != null && !frustum.isVisible(box)) {
            return;
        }
        final int color = colorFor(current);
        final int fill = (0x50 << 24) | (color & 0x00FF_FFFF);
        Gizmos.cuboid(box, GizmoStyle.strokeAndFill(color, CURRENT_STROKE, fill));

        final Vec3 labelPos = labelPos(current.pos());
        Gizmos.billboardText(label(current), labelPos,
                TextGizmo.Style.forColorAndCentered(0xFFFFFF).withScale(LABEL_SCALE));
    }

    private static Vec3 labelPos(BlockPos pos) {
        return new Vec3(pos.getX() + 0.5, pos.getY() + 1.25, pos.getZ() + 0.5);
    }

    private static String label(BlockMicroPayloads.Row row) {
        final StringBuilder text = new StringBuilder();
        text.append('#').append(row.sequence()).append(" t").append(row.tick());
        final String phase = row.phase();
        if (phase != null && !phase.isBlank()) {
            text.append(' ').append(phase);
        }
        text.append(' ').append(kindName(row.kind()));
        final String line = row.label();
        if (line != null && !line.isBlank()) {
            text.append(' ').append(line);
        }
        final String detail = row.detail();
        if (detail != null && !detail.isBlank()) {
            text.append(" \u00B7 ").append(detail);
        }
        return truncate(text.toString(), MAX_LABEL_CHARS);
    }

    private static int colorFor(BlockMicroPayloads.Row row) {
        final int base = KIND_COLORS[Math.floorMod(row.kind(), KIND_COLORS.length)];
        final String phase = row.phase();
        if (phase == null || phase.isBlank()) {
            return 0xFF000000 | (base & 0x00FF_FFFF);
        }
        final int tint = PHASE_COLORS[Math.floorMod(phase.hashCode(), PHASE_COLORS.length)];
        return 0xFF000000 | (blend(base, tint, 0.35F) & 0x00FF_FFFF);
    }

    private static int blend(int from, int to, float amount) {
        final float keep = 1.0F - amount;
        final int r = Math.round(((from >> 16) & 0xFF) * keep + ((to >> 16) & 0xFF) * amount);
        final int g = Math.round(((from >> 8) & 0xFF) * keep + ((to >> 8) & 0xFF) * amount);
        final int b = Math.round((from & 0xFF) * keep + (to & 0xFF) * amount);
        return (clamp(r) << 16) | (clamp(g) << 8) | clamp(b);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(255, value));
    }

    private static String kindName(int ordinal) {
        final BlockUpdateKind[] values = BlockUpdateKind.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal].id() : "kind" + ordinal;
    }

    private static String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, Math.max(0, max - 3)) + "...";
    }
}
