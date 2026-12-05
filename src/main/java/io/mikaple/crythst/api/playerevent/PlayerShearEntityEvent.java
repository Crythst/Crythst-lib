package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a player shears an entity.
 * Cancellation makes the entity-interaction callback fail.
 */
public final class PlayerShearEntityEvent extends AbstractPlayerEvent {
    private final Entity target;
    private final InteractionHand hand;
    private final EntityHitResult hitResult;

    public PlayerShearEntityEvent(ServerPlayer player, Entity target, InteractionHand hand, EntityHitResult hitResult) {
        super(player, true);
        this.target = Validate.notNull(target, "target");
        this.hand = Validate.notNull(hand, "hand");
        this.hitResult = hitResult;
    }

    public Entity target() {
        return target;
    }

    public InteractionHand hand() {
        return hand;
    }

    public @Nullable EntityHitResult hitResult() {
        return hitResult;
    }
}
