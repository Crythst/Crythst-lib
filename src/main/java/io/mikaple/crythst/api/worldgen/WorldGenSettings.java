package io.mikaple.crythst.api.worldgen;

import io.mikaple.crythst.util.Validate;
import net.minecraft.nbt.ByteTag;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.DoubleTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * Small immutable typed configuration bag for a world generator.
 *
 * <p>A world generator is usually configured from a datapack dimension JSON,
 * where the {@code settings} field is an arbitrary NBT compound. This class
 * keeps the common scalar types explicit instead of forcing every generator to
 * parse strings by hand:</p>
 *
 * <pre>{@code
 * WorldGenSettings settings = WorldGenSettings.EMPTY
 *         .withInt(SimpleWorldGenerator.KEY_BASE_HEIGHT, 64)
 *         .withString(SimpleWorldGenerator.KEY_SURFACE_BLOCK, "minecraft:grass_block");
 *
 * int height = settings.getInt(SimpleWorldGenerator.KEY_BASE_HEIGHT, 64);
 * }</pre>
 *
 * <p>Keys are case-sensitive and non-blank. A key belongs to at most one type;
 * assigning it with another type removes the old value. Typed getters never
 * throw for a missing key or a value of another type: they return the supplied
 * fallback. {@link #toTag()} and {@link #fromTag(CompoundTag)} round-trip all
 * four types using ordinary NBT byte/int/double/string tags.</p>
 */
public final class WorldGenSettings {
    /** Shared empty settings. */
    public static final WorldGenSettings EMPTY = new WorldGenSettings(
            Map.of(), Map.of(), Map.of(), Map.of());

    private final Map<String, String> strings;
    private final Map<String, Boolean> booleans;
    private final Map<String, Integer> ints;
    private final Map<String, Double> doubles;

    private WorldGenSettings(Map<String, String> strings,
                             Map<String, Boolean> booleans,
                             Map<String, Integer> ints,
                             Map<String, Double> doubles) {
        this.strings = Collections.unmodifiableMap(new LinkedHashMap<>(strings));
        this.booleans = Collections.unmodifiableMap(new LinkedHashMap<>(booleans));
        this.ints = Collections.unmodifiableMap(new LinkedHashMap<>(ints));
        this.doubles = Collections.unmodifiableMap(new LinkedHashMap<>(doubles));
    }

    /** Empty settings. */
    public static WorldGenSettings empty() {
        return EMPTY;
    }

    /** Wraps a raw NBT compound. Unknown or unsupported tag types are ignored. */
    public static WorldGenSettings fromTag(CompoundTag tag) {
        Objects.requireNonNull(tag, "tag");
        final Map<String, String> strings = new LinkedHashMap<>();
        final Map<String, Boolean> booleans = new LinkedHashMap<>();
        final Map<String, Integer> ints = new LinkedHashMap<>();
        final Map<String, Double> doubles = new LinkedHashMap<>();

        for (String key : tag.keySet()) {
            final Tag value = tag.get(key);
            if (value instanceof StringTag string) {
                strings.put(key, string.value());
            } else if (value instanceof ByteTag bool) {
                booleans.put(key, bool.value() != 0);
            } else if (value instanceof IntTag integer) {
                ints.put(key, integer.value());
            } else if (value instanceof DoubleTag decimal) {
                doubles.put(key, decimal.value());
            }
        }
        return new WorldGenSettings(strings, booleans, ints, doubles);
    }

    /** Serialises all typed entries as one NBT compound. */
    public CompoundTag toTag() {
        final CompoundTag tag = new CompoundTag();
        strings.forEach(tag::putString);
        booleans.forEach(tag::putBoolean);
        ints.forEach(tag::putInt);
        doubles.forEach(tag::putDouble);
        return tag;
    }

    public boolean isEmpty() {
        return strings.isEmpty() && booleans.isEmpty() && ints.isEmpty() && doubles.isEmpty();
    }

    public int size() {
        return strings.size() + booleans.size() + ints.size() + doubles.size();
    }

    /** Every configured key, regardless of its type. */
    public Set<String> keys() {
        final Set<String> keys = new LinkedHashSet<>();
        keys.addAll(strings.keySet());
        keys.addAll(booleans.keySet());
        keys.addAll(ints.keySet());
        keys.addAll(doubles.keySet());
        return Collections.unmodifiableSet(keys);
    }

    public Optional<String> findString(String key) {
        return Optional.ofNullable(strings.get(key));
    }

    public Optional<Boolean> findBoolean(String key) {
        return Optional.ofNullable(booleans.get(key));
    }

    public Optional<Integer> findInt(String key) {
        return Optional.ofNullable(ints.get(key));
    }

    public Optional<Double> findDouble(String key) {
        return Optional.ofNullable(doubles.get(key));
    }

    public String getString(String key, String fallback) {
        return strings.getOrDefault(key, fallback);
    }

    public boolean getBoolean(String key, boolean fallback) {
        final Boolean value = booleans.get(key);
        return value == null ? fallback : value;
    }

    public int getInt(String key, int fallback) {
        final Integer value = ints.get(key);
        return value == null ? fallback : value;
    }

    public double getDouble(String key, double fallback) {
        final Double value = doubles.get(key);
        return value == null ? fallback : value;
    }

    public WorldGenSettings withString(String key, String value) {
        Validate.notNull(value, "value");
        final String checked = validateKey(key);
        final Copy copy = new Copy(this);
        copy.remove(checked);
        copy.strings.put(checked, value);
        return copy.build();
    }

    public WorldGenSettings withBoolean(String key, boolean value) {
        final String checked = validateKey(key);
        final Copy copy = new Copy(this);
        copy.remove(checked);
        copy.booleans.put(checked, value);
        return copy.build();
    }

    public WorldGenSettings withInt(String key, int value) {
        final String checked = validateKey(key);
        final Copy copy = new Copy(this);
        copy.remove(checked);
        copy.ints.put(checked, value);
        return copy.build();
    }

    public WorldGenSettings withDouble(String key, double value) {
        Validate.finite(value, "value");
        final String checked = validateKey(key);
        final Copy copy = new Copy(this);
        copy.remove(checked);
        copy.doubles.put(checked, value);
        return copy.build();
    }

    /** Returns a copy without the key, whatever its type. */
    public WorldGenSettings without(String key) {
        if (key == null || !keys().contains(key)) {
            return this;
        }
        final Copy copy = new Copy(this);
        copy.remove(key);
        return copy.build();
    }

    /** Returns a copy where values from {@code other} win on key collisions. */
    public WorldGenSettings merge(WorldGenSettings other) {
        Objects.requireNonNull(other, "other");
        if (other.isEmpty()) {
            return this;
        }
        final Copy copy = new Copy(this);
        for (String key : other.keys()) {
            copy.remove(key);
        }
        copy.strings.putAll(other.strings);
        copy.booleans.putAll(other.booleans);
        copy.ints.putAll(other.ints);
        copy.doubles.putAll(other.doubles);
        return copy.build();
    }

    private static String validateKey(String key) {
        final String checked = Objects.requireNonNull(key, "key");
        if (checked.isBlank()) {
            throw new IllegalArgumentException("settings keys must not be blank");
        }
        return checked;
    }

    @Override
    public boolean equals(Object other) {
        return this == other
                || other instanceof WorldGenSettings that
                && strings.equals(that.strings)
                && booleans.equals(that.booleans)
                && ints.equals(that.ints)
                && doubles.equals(that.doubles);
    }

    @Override
    public int hashCode() {
        return Objects.hash(strings, booleans, ints, doubles);
    }

    @Override
    public String toString() {
        return "WorldGenSettings{"
                + "strings=" + strings
                + ", booleans=" + booleans
                + ", ints=" + ints
                + ", doubles=" + doubles
                + '}';
    }

    private static final class Copy {
        private final Map<String, String> strings;
        private final Map<String, Boolean> booleans;
        private final Map<String, Integer> ints;
        private final Map<String, Double> doubles;

        private Copy(WorldGenSettings source) {
            this.strings = new LinkedHashMap<>(source.strings);
            this.booleans = new LinkedHashMap<>(source.booleans);
            this.ints = new LinkedHashMap<>(source.ints);
            this.doubles = new LinkedHashMap<>(source.doubles);
        }

        private void remove(String key) {
            strings.remove(key);
            booleans.remove(key);
            ints.remove(key);
            doubles.remove(key);
        }

        private WorldGenSettings build() {
            return new WorldGenSettings(strings, booleans, ints, doubles);
        }
    }
}
