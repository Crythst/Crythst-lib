package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a player right-clicks an entity.
 * Cancellation makes the interaction callback fail.
 */
public final class PlayerEntityInteractEvent extends AbstractPlayerEvent {
    private final Entity target;
    private final InteractionHand hand;
    private final EntityHitResult hitResult;
    private final ItemStack stack;

    public PlayerEntityInteractEvent(ServerPlayer player, Entity target, InteractionHand hand, EntityHitResult hitResult, ItemStack stack) {
        super(player, true);
        this.target = Validate.notNull(target, "target");
        this.hand = Validate.notNull(hand, "hand");
        this.hitResult = hitResult;
        this.stack = Validate.notNull(stack, "stack").copy();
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

    public ItemStack stack() {
        return stack;
    }
}
