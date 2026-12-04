package io.mikaple.crythst.api.playerevent;

import net.minecraft.server.level.ServerPlayer;

/**
 * Fired before experience points are added to a player.
 * Cancellation prevents the point gain.
 */
public final class PlayerExperienceChangeEvent extends AbstractPlayerEvent {
    private final int amount;
    private final int totalExperience;
    private final int experienceLevel;
    private final float experienceProgress;

    public PlayerExperienceChangeEvent(ServerPlayer player, int amount, int totalExperience, int experienceLevel, float experienceProgress) {
        super(player, true);
        this.amount = amount;
        this.totalExperience = totalExperience;
        this.experienceLevel = experienceLevel;
        this.experienceProgress = experienceProgress;
    }

    public int amount() {
        return amount;
    }

    public int totalExperience() {
        return totalExperience;
    }

    public int experienceLevel() {
        return experienceLevel;
    }

    public float experienceProgress() {
        return experienceProgress;
    }
}
