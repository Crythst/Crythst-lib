package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Fired before fall damage is applied to a player.
 * Cancellation suppresses the fall damage and returns {@code false} to vanilla.
 */
public final class PlayerFallDamageEvent extends AbstractPlayerEvent {
    private final double fallDistance;
    private final float damageMultiplier;
    private final DamageSource source;

    public PlayerFallDamageEvent(ServerPlayer player, double fallDistance, float damageMultiplier, DamageSource source) {
        super(player, true);
        this.fallDistance = fallDistance;
        this.damageMultiplier = damageMultiplier;
        this.source = Validate.notNull(source, "source");
    }

    public double fallDistance() {
        return fallDistance;
    }

    public float damageMultiplier() {
        return damageMultiplier;
    }

    public DamageSource source() {
        return source;
    }
}
