package io.mikaple.crythst.integration.minecraft.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerAttackEntityEvent;
import io.mikaple.crythst.api.playerevent.PlayerBlockInteractEvent;
import io.mikaple.crythst.api.playerevent.PlayerBlockPlaceEvent;
import io.mikaple.crythst.api.playerevent.PlayerBucketUseEvent;
import io.mikaple.crythst.api.playerevent.PlayerEntityInteractEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerItemUseEvent;
import io.mikaple.crythst.api.playerevent.PlayerLeashEntityEvent;
import io.mikaple.crythst.api.playerevent.PlayerShearEntityEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Leashable;
import net.minecraft.world.entity.Shearable;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.LeadItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;

/**
 * Fabric callback bodies for player behaviour events.
 *
 * <p>Keeping the routing here leaves the mixins small and makes the
 * cancellation policy explicit: every cancelable callback returns
 * {@link InteractionResult#FAIL} (or {@code false} for the boolean break
 * callback) so vanilla really skips the action.</p>
 */
public final class PlayerEventHooks {
    private PlayerEventHooks() {
    }

    /**
     * Block right-click path. Fires the general block interaction event first,
     * then placement and bucket events when they apply.
     */
    public static InteractionResult onUseBlock(ServerPlayer player, ServerLevel level,
                                               InteractionHand hand, BlockHitResult hitResult) {
        final ItemStack stack = player.getItemInHand(hand);

        if (!PlayerEvents.fire(new PlayerBlockInteractEvent(
                player, level, hitResult.getBlockPos(), hitResult.getDirection(),
                hand, stack, hitResult))) {
            return InteractionResult.FAIL;
        }
        if (stack.getItem() instanceof BlockItem
                && !PlayerEvents.fire(new PlayerBlockPlaceEvent(
                player, level, hitResult.getBlockPos(), hitResult.getDirection(),
                hand, stack, hitResult))) {
            return InteractionResult.FAIL;
        }
        if (stack.getItem() instanceof BucketItem
                && !PlayerEvents.fire(new PlayerBucketUseEvent(player, hand, stack, hitResult))) {
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }

    /**
     * Item right-click path (air or a use that vanilla routes through
     * {@code useItem}). Fires item-use and bucket events.
     */
    public static InteractionResult onUseItem(ServerPlayer player, InteractionHand hand) {
        final ItemStack stack = player.getItemInHand(hand);
        if (stack.isEmpty()) {
            return InteractionResult.PASS;
        }

        final boolean itemAllowed =
                PlayerEvents.fire(new PlayerItemUseEvent(player, hand, stack));
        final boolean bucketAllowed = !(stack.getItem() instanceof BucketItem)
                || PlayerEvents.fire(new PlayerBucketUseEvent(player, hand, stack, null));
        return itemAllowed && bucketAllowed ? InteractionResult.PASS : InteractionResult.FAIL;
    }

    /** Left-click on an entity. */
    public static InteractionResult onAttackEntity(ServerPlayer player, Entity target,
                                                   InteractionHand hand, EntityHitResult hitResult) {
        final ItemStack stack = player.getItemInHand(hand);
        return PlayerEvents.fire(new PlayerAttackEntityEvent(
                player, target, hand, hitResult, stack))
                ? InteractionResult.PASS : InteractionResult.FAIL;
    }

    /**
     * Right-click on an entity. The general interaction event runs first, then
     * the more specific leash and shear events.
     */
    public static InteractionResult onUseEntity(ServerPlayer player, Entity target,
                                                InteractionHand hand, EntityHitResult hitResult) {
        final ItemStack stack = player.getItemInHand(hand);
        if (!PlayerEvents.fire(new PlayerEntityInteractEvent(
                player, target, hand, hitResult, stack))) {
            return InteractionResult.FAIL;
        }
        if (stack.getItem() instanceof LeadItem && target instanceof Leashable
                && !PlayerEvents.fire(new PlayerLeashEntityEvent(
                player, target, hand, hitResult))) {
            return InteractionResult.FAIL;
        }
        if (stack.getItem() instanceof ShearsItem && target instanceof Shearable
                && !PlayerEvents.fire(new PlayerShearEntityEvent(
                player, target, hand, hitResult))) {
            return InteractionResult.FAIL;
        }
        return InteractionResult.PASS;
    }
}
