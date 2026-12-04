package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Animal;

/**
 * Fired when a player starts an animal breeding (feeding it into love mode).
 * Observational only.
 */
public final class PlayerBreedEvent extends AbstractPlayerEvent {
    private final Animal animal;

    public PlayerBreedEvent(ServerPlayer player, Animal animal) {
        super(player, false);
        this.animal = Validate.notNull(animal, "animal");
    }

    public Animal animal() {
        return animal;
    }
}
