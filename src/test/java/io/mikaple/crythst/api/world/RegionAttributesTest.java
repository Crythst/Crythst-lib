package io.mikaple.crythst.api.world;

import net.minecraft.nbt.CompoundTag;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RegionAttributesTest {
    @Test
    void constructionIsDefensiveAndImmutable() {
        final Map<String, String> source = new LinkedHashMap<>();
        source.put("a", "1");
        final RegionAttributes attributes = new RegionAttributes(source);
        source.put("a", "2");
        source.put("b", "3");

        assertEquals("1", attributes.getString("a", "missing"));
        assertFalse(attributes.contains("b"));
        assertThrows(UnsupportedOperationException.class,
                () -> attributes.asMap().put("c", "4"));
    }

    @Test
    void typedGettersUseDefaultsForMissingOrMalformedValues() {
        final RegionAttributes attributes = new RegionAttributes(Map.of(
                "flag", "YES",
                "count", "17",
                "ratio", "2.5",
                "broken", "not-a-number"));

        assertTrue(attributes.getBoolean("flag", false));
        assertTrue(attributes.getBoolean("missing", true));
        assertEquals(17, attributes.getInt("count", -1));
        assertEquals(-1, attributes.getInt("broken", -1));
        assertEquals(2.5, attributes.getDouble("ratio", -1.0));
        assertEquals(7.0, attributes.getDouble("broken", 7.0));
        assertEquals("fallback", attributes.getString("missing", "fallback"));
    }

    @Test
    void withWithoutAndMergeReturnCopies() {
        final RegionAttributes base = RegionAttributes.EMPTY.with("a", "1");
        final RegionAttributes replaced = base.with("a", "2").with("b", "3");
        final RegionAttributes merged = base.merge(new RegionAttributes(Map.of("a", "9")));

        assertEquals("1", base.getString("a", ""));
        assertEquals("2", replaced.getString("a", ""));
        assertEquals("3", replaced.getString("b", ""));
        assertEquals("9", merged.getString("a", ""));
        assertFalse(replaced.without("a").contains("a"));
    }

    @Test
    void nbtRoundTripSkipsNonStringEntries() {
        final RegionAttributes attributes = new RegionAttributes(Map.of("name", "spawn", "guard", "false"));
        final CompoundTag tag = attributes.toTag();
        tag.putInt("not-a-string", 3);

        assertEquals(attributes, RegionAttributes.fromTag(tag));
    }

    @Test
    void blankKeysAreRejected() {
        assertThrows(IllegalArgumentException.class,
                () -> new RegionAttributes(Map.of(" ", "value")));
    }
}
