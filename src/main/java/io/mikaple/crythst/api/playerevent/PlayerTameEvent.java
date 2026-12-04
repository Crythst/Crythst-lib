package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.TamableAnimal;

/**
 * Fired when a player tames a tamable animal.
 * Observational only.
 */
public final class PlayerTameEvent extends AbstractPlayerEvent {
    private final TamableAnimal animal;

    public PlayerTameEvent(ServerPlayer player, TamableAnimal animal) {
        super(player, false);
        this.animal = Validate.notNull(animal, "animal");
    }

    public TamableAnimal animal() {
        return animal;
    }
}
