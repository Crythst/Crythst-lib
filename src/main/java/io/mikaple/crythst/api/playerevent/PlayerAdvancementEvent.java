package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired when a player is awarded an advancement.
 * Observational only.
 */
public final class PlayerAdvancementEvent extends AbstractPlayerEvent {
    private final AdvancementHolder advancement;
    private final String criterion;

    public PlayerAdvancementEvent(ServerPlayer player, AdvancementHolder advancement, String criterion) {
        super(player, false);
        this.advancement = Validate.notNull(advancement, "advancement");
        this.criterion = Validate.notNull(criterion, "criterion");
    }

    public AdvancementHolder advancement() {
        return advancement;
    }

    public String criterion() {
        return criterion;
    }
}
