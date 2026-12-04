package io.mikaple.crythst.integration.minecraft.playerevent;

import io.mikaple.crythst.api.playerevent.PlayerAdvancementEvent;
import io.mikaple.crythst.api.playerevent.PlayerBlockBreakEvent;
import io.mikaple.crythst.api.playerevent.PlayerChatEvent;
import io.mikaple.crythst.api.playerevent.PlayerDamageDealtEvent;
import io.mikaple.crythst.api.playerevent.PlayerDamageTakenEvent;
import io.mikaple.crythst.api.playerevent.PlayerDeathEvent;
import io.mikaple.crythst.api.playerevent.PlayerDimensionChangeEvent;
import io.mikaple.crythst.api.playerevent.PlayerEvents;
import io.mikaple.crythst.api.playerevent.PlayerJoinEvent;
import io.mikaple.crythst.api.playerevent.PlayerKillEntityEvent;
import io.mikaple.crythst.api.playerevent.PlayerQuitEvent;
import io.mikaple.crythst.api.playerevent.PlayerRespawnEvent;
import io.mikaple.crythst.api.playerevent.PlayerSleepEvent;
import io.mikaple.crythst.api.playerevent.PlayerWakeEvent;
import net.fabricmc.fabric.api.entity.event.v1.EntitySleepEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityCombatEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.player.AttackEntityCallback;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.event.player.UseItemCallback;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;

import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Wires Crythst player events to Fabric callbacks.
 *
 * <p>Call {@link #register()} once from the common mod initializer. The method
 * is idempotent. Mixins cover the remaining hooks; see
 * {@code crythst.mixins.json} and the {@code mixin.playerevent} package.</p>
 *
 * <p>Manual verification points for hooks that cannot be unit tested:</p>
 * <ul>
 *   <li>join/quit/respawn/death/dimension/sleep/wake with a real server;</li>
 *   <li>chat and command cancellation visibly blocking the message/command;</li>
 *   <li>block break/place/interact and item drop cancellation;</li>
 *   <li>movement packet cancellation correcting the client position;</li>
 *   <li>inventory click, sign edit, farmland trample and menu open/close;</li>
 *   <li>projectile launch, shield block, fishing retrieve, breed and tame.</li>
 * </ul>
 */
public final class PlayerEventModule {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private PlayerEventModule() {
    }

    /** Registers every Fabric callback used by the player event bus. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        PlayerEvents.setEnabled(true);

        ServerPlayerEvents.JOIN.register(player ->
                PlayerEvents.dispatch(new PlayerJoinEvent(player)));
        ServerPlayerEvents.LEAVE.register(player ->
                PlayerEvents.dispatch(new PlayerQuitEvent(player)));
        ServerPlayerEvents.AFTER_RESPAWN.register((player, oldPlayer, alive) ->
                PlayerEvents.dispatch(new PlayerRespawnEvent(player, oldPlayer, alive)));

        ServerLivingEntityEvents.ALLOW_DEATH.register((entity, source, damage) -> {
            if (entity instanceof ServerPlayer player) {
                return PlayerEvents.fire(new PlayerDeathEvent(player, source, damage));
            }
            return true;
        });

        ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register(
                (player, origin, destination) ->
                        PlayerEvents.dispatch(new PlayerDimensionChangeEvent(
                                player, origin, destination)));

        EntitySleepEvents.START_SLEEPING.register((entity, pos) -> {
            if (entity instanceof ServerPlayer player) {
                PlayerEvents.dispatch(new PlayerSleepEvent(player, pos));
            }
        });
        EntitySleepEvents.STOP_SLEEPING.register((entity, pos) -> {
            if (entity instanceof ServerPlayer player) {
                PlayerEvents.dispatch(new PlayerWakeEvent(player, pos));
            }
        });

        PlayerBlockBreakEvents.BEFORE.register((level, player, pos, state, blockEntity) -> {
            if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
                return PlayerEvents.fire(new PlayerBlockBreakEvent(
                        serverPlayer, serverLevel, pos, state, blockEntity));
            }
            return true;
        });

        UseBlockCallback.EVENT.register((player, level, hand, hitResult) -> {
            if (player instanceof ServerPlayer serverPlayer && level instanceof ServerLevel serverLevel) {
                return PlayerEventHooks.onUseBlock(serverPlayer, serverLevel, hand, hitResult);
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        UseItemCallback.EVENT.register((player, level, hand) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                return PlayerEventHooks.onUseItem(serverPlayer, hand);
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        AttackEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                return PlayerEventHooks.onAttackEntity(serverPlayer, entity, hand, hitResult);
            }
            return net.minecraft.world.InteractionResult.PASS;
        });
        UseEntityCallback.EVENT.register((player, level, hand, entity, hitResult) -> {
            if (player instanceof ServerPlayer serverPlayer) {
                return PlayerEventHooks.onUseEntity(serverPlayer, entity, hand, hitResult);
            }
            return net.minecraft.world.InteractionResult.PASS;
        });

        ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
            if (entity instanceof ServerPlayer player) {
                return PlayerEvents.fire(new PlayerDamageTakenEvent(player, source, amount));
            }
            return true;
        });
        ServerLivingEntityEvents.AFTER_DAMAGE.register(
                (entity, source, damage, blockedDamage, killed) -> {
                    final Entity attacker = source.getEntity();
                    if (attacker instanceof ServerPlayer player) {
                        PlayerEvents.dispatch(new PlayerDamageDealtEvent(
                                player, entity, source, damage, blockedDamage, killed));
                    }
                });

        ServerEntityCombatEvents.AFTER_KILLED_OTHER_ENTITY.register(
                (level, killer, victim, source) -> {
                    if (killer instanceof ServerPlayer player) {
                        PlayerEvents.dispatch(new PlayerKillEntityEvent(player, victim, source));
                    }
                });

        ServerMessageEvents.ALLOW_CHAT_MESSAGE.register((message, sender, params) ->
                PlayerEvents.fire(new PlayerChatEvent(
                        sender, message, message.signedContent())));
    }

    /** Whether {@link #register()} has completed. Primarily diagnostic. */
    public static boolean registered() {
        return REGISTERED.get();
    }
}
