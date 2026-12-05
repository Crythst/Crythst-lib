package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a player attacks an entity.
 * Cancellation makes the attack callback fail, preventing the attack.
 */
public final class PlayerAttackEntityEvent extends AbstractPlayerEvent {
    private final Entity target;
    private final InteractionHand hand;
    private final EntityHitResult hitResult;
    private final ItemStack weapon;

    public PlayerAttackEntityEvent(ServerPlayer player, Entity target, InteractionHand hand, EntityHitResult hitResult, ItemStack weapon) {
        super(player, true);
        this.target = Validate.notNull(target, "target");
        this.hand = Validate.notNull(hand, "hand");
        this.hitResult = hitResult;
        this.weapon = Validate.notNull(weapon, "weapon").copy();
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

    public ItemStack weapon() {
        return weapon;
    }
}
