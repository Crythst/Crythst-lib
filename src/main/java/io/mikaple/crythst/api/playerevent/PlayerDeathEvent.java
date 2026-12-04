package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Fired before a player dies.
 * Cancellation prevents the death from being applied by vanilla (the player
 * stays alive at their current health).
 */
public final class PlayerDeathEvent extends AbstractPlayerEvent {
    private final DamageSource source;
    private final float damage;

    public PlayerDeathEvent(ServerPlayer player, DamageSource source, float damage) {
        super(player, true);
        this.source = Validate.notNull(source, "source");
        this.damage = damage;
    }

    public DamageSource source() {
        return source;
    }

    public float damage() {
        return damage;
    }
}
