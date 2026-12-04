package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.Projectile;

/**
 * Fired when a projectile is assigned a player owner, covering arrows, eggs,
 * snowballs, pearls and similar launched projectiles. Observational only.
 */
public final class PlayerProjectileLaunchEvent extends AbstractPlayerEvent {
    private final Projectile projectile;

    public PlayerProjectileLaunchEvent(ServerPlayer player, Projectile projectile) {
        super(player, false);
        this.projectile = Validate.notNull(projectile, "projectile");
    }

    public Projectile projectile() {
        return projectile;
    }
}
