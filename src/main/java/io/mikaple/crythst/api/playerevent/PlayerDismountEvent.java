package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

/**
 * Fired before a player is removed from their vehicle.
 * Cancellation keeps the player riding. Vanilla also calls this during death
 * and teleport cleanup; listeners should inspect the player state before
 * blocking those paths.
 */
public final class PlayerDismountEvent extends AbstractPlayerEvent {
    private final Entity vehicle;

    public PlayerDismountEvent(ServerPlayer player, Entity vehicle) {
        super(player, true);
        this.vehicle = Validate.notNull(vehicle, "vehicle");
    }

    public Entity vehicle() {
        return vehicle;
    }
}
