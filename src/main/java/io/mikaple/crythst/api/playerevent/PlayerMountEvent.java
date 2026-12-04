package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Fired before a player starts riding an entity.
 * Cancellation returns {@code false} to vanilla and prevents mounting.
 */
public final class PlayerMountEvent extends AbstractPlayerEvent {
    private final Entity vehicle;
    private final boolean force;

    public PlayerMountEvent(ServerPlayer player, Entity vehicle, boolean force) {
        super(player, true);
        this.vehicle = Validate.notNull(vehicle, "vehicle");
        this.force = force;
    }

    public Entity vehicle() {
        return vehicle;
    }

    public boolean force() {
        return force;
    }
}
