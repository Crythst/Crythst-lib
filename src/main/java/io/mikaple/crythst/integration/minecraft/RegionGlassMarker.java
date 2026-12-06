package io.mikaple.crythst.integration.minecraft;

import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.Display;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.DyeColor;

import java.util.UUID;

/**
 * Shared identity for the server-spawned glass marker entities.
 *
 * <p>Vanilla clients cannot run Crythst's gizmo overlay, so the server spawns a
 * {@link Display.BlockDisplay} holding a stained-glass block at each visualized
 * entity. The marker carries a fixed hidden custom name. Crythst clients use
 * {@link #isMarker(Entity)} to suppress the vanilla entity render and draw the
 * same color as a client-side overlay instead.</p>
 */
public final class RegionGlassMarker {
    /** Hidden custom name that identifies a server-side marker entity. */
    public static final String CUSTOM_NAME = "crythst:region_glass";

    private RegionGlassMarker() {
    }

    /** Stable palette color for an entity, shared by server and client. */
    public static DyeColor color(UUID id) {
        final long most = id.getMostSignificantBits();
        final long least = id.getLeastSignificantBits();
        final int index = Math.floorMod((int) (most ^ (most >>> 32)
                ^ least ^ (least >>> 32)), DyeColor.VALUES.size());
        return DyeColor.byId(index);
    }

    /** Whether the entity is a glass marker spawned for vanilla clients. */
    public static boolean isMarker(Entity entity) {
        if (!(entity instanceof Display.BlockDisplay)) {
            return false;
        }
        final Component name = entity.getCustomName();
        return name != null && CUSTOM_NAME.equals(name.getString());
    }

    /** Applies the hidden marker name to a newly created display entity. */
    public static void tag(Entity entity) {
        entity.setCustomName(Component.literal(CUSTOM_NAME));
        entity.setCustomNameVisible(false);
    }
}
