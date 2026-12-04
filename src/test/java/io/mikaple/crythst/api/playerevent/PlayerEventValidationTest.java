package io.mikaple.crythst.api.playerevent;

import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PlayerEventValidationTest {
    private static final ResourceKey<Level> DIMENSION = ResourceKey.create(
            ResourceKey.createRegistryKey(Identifier.withDefaultNamespace("dimension")),
            Identifier.withDefaultNamespace("overworld"));

    @Test
    void concreteEventsRejectMissingPlayer() {
        assertThrows(NullPointerException.class,
                () -> new PlayerJoinEvent(null));
        assertThrows(NullPointerException.class,
                () -> new PlayerSprintToggleEvent(null, true));
        assertThrows(NullPointerException.class,
                () -> new PlayerCommandEvent(null, "/say hi", null));
    }

    @Test
    void snapshotRejectsMissingIdentityAndInvalidNumbers() {
        assertThrows(NullPointerException.class,
                () -> snapshot(null, "Alice", 20.0f, 0.0f));
        assertThrows(NullPointerException.class,
                () -> snapshot(UUID.randomUUID(), null, 20.0f, 0.0f));
        assertThrows(IllegalArgumentException.class,
                () -> snapshot(UUID.randomUUID(), "Alice", Float.NaN, 0.0f));
        assertThrows(IllegalArgumentException.class,
                () -> snapshot(UUID.randomUUID(), "Alice", 20.0f, Float.POSITIVE_INFINITY));
    }

    @Test
    void snapshotKeepsValidValues() {
        final UUID id = UUID.randomUUID();
        final PlayerBehaviorSnapshot snapshot = snapshot(id, "Alice", 19.5f, 0.25f);

        assertEquals(id, snapshot.playerId());
        assertEquals("Alice", snapshot.playerName());
        assertEquals(GameType.SURVIVAL, snapshot.gameMode());
        assertEquals(19.5f, snapshot.health());
    }

    private static PlayerBehaviorSnapshot snapshot(UUID id, String name, float health, float progress) {
        return new PlayerBehaviorSnapshot(
                id,
                name,
                Vec3.ZERO,
                DIMENSION,
                GameType.SURVIVAL,
                null,
                Vec3.ZERO,
                false,
                false,
                false,
                true,
                health,
                20,
                3,
                progress);
    }
}
