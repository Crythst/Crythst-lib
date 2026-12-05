package io.mikaple.crythst.api.worldgen;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class WorldGenSettingsTest {
    @Test
    void typedValuesAreStoredAndReadWithoutCoercion() {
        final WorldGenSettings settings = WorldGenSettings.EMPTY
                .withString("name", "plains")
                .withBoolean("flag", true)
                .withInt("height", 64)
                .withDouble("scale", 2.5);

        assertEquals("plains", settings.getString("name", "fallback"));
        assertTrue(settings.getBoolean("flag", false));
        assertEquals(64, settings.getInt("height", -1));
        assertEquals(2.5, settings.getDouble("scale", -1.0));

        // Typed getters deliberately do not parse a value of another type.
        assertEquals(-1, settings.getInt("name", -1));
        assertEquals(0.0, settings.getDouble("height", 0.0));
        assertEquals("fallback", settings.getString("height", "fallback"));
        assertFalse(settings.getBoolean("scale", false));

        assertEquals(4, settings.size());
        assertEquals(4, settings.keys().size());
    }

    @Test
    void nbtRoundTripPreservesEveryType() {
        final WorldGenSettings original = WorldGenSettings.EMPTY
                .withString("base_block", "minecraft:stone")
                .withBoolean("spawn_mobs", false)
                .withInt("height", 384)
                .withDouble("noise_scale", 0.125);

        final CompoundTag tag = original.toTag();
        final WorldGenSettings decoded = WorldGenSettings.fromTag(tag);

        assertEquals(original, decoded);
        assertEquals("minecraft:stone", tag.getStringOr("base_block", ""));
        assertFalse(tag.getBooleanOr("spawn_mobs", true));
        assertEquals(384, tag.getIntOr("height", -1));
        assertEquals(0.125, tag.getDoubleOr("noise_scale", -1.0));
    }

    @Test
    void fromTagIgnoresUnsupportedTagTypes() {
        final CompoundTag tag = new CompoundTag();
        tag.putString("name", "test");
        tag.putLong("long", 5L);

        final WorldGenSettings decoded = WorldGenSettings.fromTag(tag);

        assertEquals("test", decoded.getString("name", ""));
        assertFalse(decoded.keys().contains("long"));
        assertEquals(1, decoded.size());
    }

    @Test
    void assigningTheSameKeyReplacesItsOldType() {
        final WorldGenSettings settings = WorldGenSettings.EMPTY
                .withInt("value", 3)
                .withString("value", "three");

        assertEquals("three", settings.getString("value", ""));
        assertEquals(-1, settings.getInt("value", -1));
        assertEquals(1, settings.size());
    }

    @Test
    void mergeUsesTheRightHandSideOnCollisions() {
        final WorldGenSettings base = WorldGenSettings.EMPTY
                .withInt("height", 64)
                .withString("name", "base");
        final WorldGenSettings override = WorldGenSettings.EMPTY
                .withInt("height", 128)
                .withString("height", "not-an-int");

        final WorldGenSettings merged = base.merge(override);

        assertEquals("not-an-int", merged.getString("height", ""));
        assertEquals(-1, merged.getInt("height", -1));
        assertEquals("base", merged.getString("name", ""));
    }

    @Test
    void withoutAndEmptyAreSafe() {
        final WorldGenSettings settings = WorldGenSettings.EMPTY.withInt("a", 1);
        assertEquals(WorldGenSettings.EMPTY, settings.without("a"));
        assertEquals(settings, settings.without("missing"));
        assertTrue(WorldGenSettings.EMPTY.isEmpty());
        assertNotEquals(WorldGenSettings.EMPTY, settings);
    }

    @Test
    void invalidKeysAndValuesAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> WorldGenSettings.EMPTY.withInt(" ", 1));
        assertThrows(NullPointerException.class,
                () -> WorldGenSettings.EMPTY.withString("key", null));
        assertThrows(IllegalArgumentException.class,
                () -> WorldGenSettings.EMPTY.withDouble("key", Double.NaN));
        assertThrows(NullPointerException.class,
                () -> WorldGenSettings.fromTag(null));
    }
}
