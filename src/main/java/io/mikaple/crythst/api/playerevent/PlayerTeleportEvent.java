package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Relative;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

/**
 * Fired before a direct teleport of a player.
 *
 * <p>This event covers the {@code teleportTo} path used by commands and other
 * server code. Portal and respawn transitions are reported separately by
 * {@link PlayerDimensionChangeEvent} and {@link PlayerRespawnEvent}.
 * Cancellation returns {@code false} to the teleport caller; the player stays
 * at the original position.</p>
 */
public final class PlayerTeleportEvent extends AbstractPlayerEvent {
    private final ServerLevel targetLevel;
    private final Vec3 from;
    private final Vec3 to;
    private final Set<Relative> relatives;

    public PlayerTeleportEvent(ServerPlayer player, ServerLevel targetLevel, Vec3 from, Vec3 to,
                               Set<Relative> relatives) {
        super(player, targetLevel, true);
        this.targetLevel = Validate.notNull(targetLevel, "targetLevel");
        this.from = Validate.notNull(from, "from");
        this.to = Validate.notNull(to, "to");
        this.relatives = Set.copyOf(Validate.notNull(relatives, "relatives"));
    }

    /** Level the player is being teleported to. */
    public ServerLevel targetLevel() {
        return targetLevel;
    }

    /** Position before the teleport. */
    public Vec3 from() {
        return from;
    }

    /** Requested position. Relative coordinates have not been resolved. */
    public Vec3 to() {
        return to;
    }

    /** Relative-coordinate flags supplied by the caller. */
    public Set<Relative> relatives() {
        return relatives;
    }
}
