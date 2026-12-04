package io.mikaple.crythst.api.world;

import io.mikaple.crythst.util.Validate;
import net.minecraft.nbt.CompoundTag;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Immutable string key/value attributes attached to a {@link WorldRegion}.
 *
 * <p>Attributes are deliberately untyped on disk so an add-on can store its
 * own metadata without changing Crythst. The typed getters are convenience
 * parsers: a missing or malformed value returns the supplied default instead
 * of throwing. Keys are case-sensitive, non-blank strings; values may be
 * empty. Construction copies the input map, and {@link #asMap()} always
 * returns an unmodifiable view.</p>
 */
public final class RegionAttributes {
    /** Shared empty instance. */
    public static final RegionAttributes EMPTY = new RegionAttributes(Map.of());

    private final Map<String, String> values;

    public RegionAttributes(Map<String, String> values) {
        Objects.requireNonNull(values, "values");
        final Map<String, String> copy = new LinkedHashMap<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            final String key = entry.getKey();
            final String value = entry.getValue();
            if (key == null || key.isBlank()) {
                throw new IllegalArgumentException("attribute keys must not be blank");
            }
            copy.put(key, Objects.requireNonNull(value, "attribute value for " + key));
        }
        this.values = Collections.unmodifiableMap(copy);
    }

    /** Empty attributes. */
    public static RegionAttributes empty() {
        return EMPTY;
    }

    /** Unmodifiable attribute map, in insertion order. */
    public Map<String, String> asMap() {
        return values;
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    public int size() {
        return values.size();
    }

    public boolean contains(String key) {
        return key != null && values.containsKey(key);
    }

    /** Raw value lookup; empty when the key is absent. */
    public Optional<String> find(String key) {
        return key == null ? Optional.empty() : Optional.ofNullable(values.get(key));
    }

    public String getString(String key, String fallback) {
        return values.getOrDefault(key, fallback);
    }

    /** Parses {@code true/false}, {@code yes/no} or {@code 1/0}; otherwise returns the fallback. */
    public boolean getBoolean(String key, boolean fallback) {
        final String value = values.get(key);
        if (value == null) {
            return fallback;
        }
        return switch (value.trim().toLowerCase(java.util.Locale.ROOT)) {
            case "true", "yes", "on", "1" -> true;
            case "false", "no", "off", "0" -> false;
            default -> fallback;
        };
    }

    public int getInt(String key, int fallback) {
        final String value = values.get(key);
        if (value == null) {
            return fallback;
        }
        try {
            return Integer.parseInt(value.trim());
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    public double getDouble(String key, double fallback) {
        final String value = values.get(key);
        if (value == null) {
            return fallback;
        }
        try {
            final double parsed = Double.parseDouble(value.trim());
            return Double.isFinite(parsed) ? parsed : fallback;
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    /** Returns a copy with one key replaced or added. */
    public RegionAttributes with(String key, String value) {
        Validate.notNull(key, "key");
        Validate.notNull(value, "value");
        final Map<String, String> copy = new LinkedHashMap<>(values);
        copy.put(key, value);
        return new RegionAttributes(copy);
    }

    /** Returns a copy without the key. */
    public RegionAttributes without(String key) {
        if (key == null || !values.containsKey(key)) {
            return this;
        }
        final Map<String, String> copy = new LinkedHashMap<>(values);
        copy.remove(key);
        return new RegionAttributes(copy);
    }

    /** Returns a copy where values from {@code other} win on key collisions. */
    public RegionAttributes merge(RegionAttributes other) {
        Objects.requireNonNull(other, "other");
        if (other.isEmpty()) {
            return this;
        }
        final Map<String, String> copy = new LinkedHashMap<>(values);
        copy.putAll(other.values);
        return new RegionAttributes(copy);
    }

    /** Serialises attributes as an NBT compound. */
    public CompoundTag toTag() {
        final CompoundTag tag = new CompoundTag();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            tag.putString(entry.getKey(), entry.getValue());
        }
        return tag;
    }

    /** Reads an NBT compound previously produced by {@link #toTag()}. */
    public static RegionAttributes fromTag(CompoundTag tag) {
        Objects.requireNonNull(tag, "tag");
        final Map<String, String> values = new LinkedHashMap<>();
        for (String key : tag.keySet()) {
            tag.getString(key).ifPresent(value -> values.put(key, value));
        }
        return values.isEmpty() ? EMPTY : new RegionAttributes(values);
    }

    @Override
    public boolean equals(Object other) {
        return this == other
                || other instanceof RegionAttributes that && values.equals(that.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return "RegionAttributes" + values;
    }
}
