package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;

/**
 * Fired after a player deals damage to a living entity.
 * Observational only.
 */
public final class PlayerDamageDealtEvent extends AbstractPlayerEvent {
    private final Entity victim;
    private final DamageSource source;
    private final float damage;
    private final float blockedDamage;
    private final boolean killed;

    public PlayerDamageDealtEvent(ServerPlayer player, Entity victim, DamageSource source, float damage, float blockedDamage, boolean killed) {
        super(player, false);
        this.victim = Validate.notNull(victim, "victim");
        this.source = Validate.notNull(source, "source");
        this.damage = damage;
        this.blockedDamage = blockedDamage;
        this.killed = killed;
    }

    public Entity victim() {
        return victim;
    }

    public DamageSource source() {
        return source;
    }

    public float damage() {
        return damage;
    }

    public float blockedDamage() {
        return blockedDamage;
    }

    public boolean killed() {
        return killed;
    }
}
