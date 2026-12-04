package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;

/**
 * Fired when a player's shield or blocking item reduces incoming damage.
 * Cancellation restores the original damage amount, effectively making the
 * block fail for this hit.
 */
public final class PlayerShieldBlockEvent extends AbstractPlayerEvent {
    private final DamageSource source;
    private final float originalDamage;
    private final float blockedDamage;

    public PlayerShieldBlockEvent(ServerPlayer player, ServerLevel level, DamageSource source, float originalDamage, float blockedDamage) {
        super(player, level, true);
        this.source = Validate.notNull(source, "source");
        this.originalDamage = originalDamage;
        this.blockedDamage = blockedDamage;
    }

    public DamageSource source() {
        return source;
    }

    public float originalDamage() {
        return originalDamage;
    }

    public float blockedDamage() {
        return blockedDamage;
    }
}
