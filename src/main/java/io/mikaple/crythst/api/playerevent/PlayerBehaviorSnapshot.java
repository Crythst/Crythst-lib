package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.UUID;

/**
 * Immutable snapshot of the player state most listeners need.
 *
 * <p>Use this instead of reaching through live player objects when an event is
 * forwarded to another subsystem. The main-hand stack is copied, so later
 * inventory changes do not mutate the snapshot.</p>
 *
 * @param playerId           stable player UUID
 * @param playerName         game-profile name
 * @param position           current position
 * @param dimension          current dimension key
 * @param gameMode           current game mode
 * @param mainHand           copied main-hand stack
 * @param movement           current delta movement
 * @param sprinting          sprinting flag
 * @param sneaking           shift-key flag
 * @param flying             abilities flying flag
 * @param onGround           ground flag
 * @param health             current health
 * @param foodLevel          current food level
 * @param experienceLevel    current XP level
 * @param experienceProgress current XP progress in {@code [0, 1)}
 */
public record PlayerBehaviorSnapshot(
        UUID playerId,
        String playerName,
        Vec3 position,
        ResourceKey<Level> dimension,
        GameType gameMode,
        ItemStack mainHand,
        Vec3 movement,
        boolean sprinting,
        boolean sneaking,
        boolean flying,
        boolean onGround,
        float health,
        int foodLevel,
        int experienceLevel,
        float experienceProgress
) {
    public PlayerBehaviorSnapshot {
        Validate.notNull(playerId, "playerId");
        Validate.notNull(playerName, "playerName");
        Validate.notNull(position, "position");
        Validate.notNull(dimension, "dimension");
        Validate.notNull(gameMode, "gameMode");
        Validate.notNull(movement, "movement");
        if (mainHand == null) {
            mainHand = ItemStack.EMPTY;
        } else {
            mainHand = mainHand.copy();
        }
        Validate.finite(health, "health");
        Validate.finite(experienceProgress, "experienceProgress");
        Validate.atLeast(foodLevel, 0, "foodLevel");
        Validate.atLeast(experienceLevel, 0, "experienceLevel");
    }

    /** Captures the player's current state. Must be called on the server thread. */
    public static PlayerBehaviorSnapshot of(ServerPlayer player) {
        Validate.notNull(player, "player");
        return new PlayerBehaviorSnapshot(
                player.getUUID(),
                player.getGameProfile().name(),
                player.position(),
                player.level().dimension(),
                player.gameMode(),
                player.getMainHandItem(),
                player.getDeltaMovement(),
                player.isSprinting(),
                player.isShiftKeyDown(),
                player.getAbilities().flying,
                player.onGround(),
                player.getHealth(),
                player.getFoodData().getFoodLevel(),
                player.experienceLevel,
                player.experienceProgress
        );
    }
}
