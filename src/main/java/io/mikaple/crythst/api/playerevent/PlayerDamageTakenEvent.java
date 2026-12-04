package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Fired before a player receives damage.
 * Cancellation rejects the damage roll in Fabric's damage callback.
 */
public final class PlayerDamageTakenEvent extends AbstractPlayerEvent {
    private final DamageSource source;
    private final float amount;

    public PlayerDamageTakenEvent(ServerPlayer player, DamageSource source, float amount) {
        super(player, true);
        this.source = Validate.notNull(source, "source");
        this.amount = amount;
    }

    public DamageSource source() {
        return source;
    }

    public float amount() {
        return amount;
    }
}
