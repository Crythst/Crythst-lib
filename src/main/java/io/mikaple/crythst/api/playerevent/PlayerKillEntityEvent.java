package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;

/**
 * Fired after a player kills a living entity.
 * Observational only.
 */
public final class PlayerKillEntityEvent extends AbstractPlayerEvent {
    private final LivingEntity victim;
    private final DamageSource source;

    public PlayerKillEntityEvent(ServerPlayer player, LivingEntity victim, DamageSource source) {
        super(player, false);
        this.victim = Validate.notNull(victim, "victim");
        this.source = Validate.notNull(source, "source");
    }

    public LivingEntity victim() {
        return victim;
    }

    public DamageSource source() {
        return source;
    }
}
