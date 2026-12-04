package io.mikaple.crythst.api.world;

import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.level.Level;

import java.util.Objects;
import java.util.regex.Pattern;

/**
 * Immutable definition of one named world region.
 *
 * <p>A region belongs to exactly one dimension and is persisted in that
 * dimension's saved data. Names are stable identifiers used by commands and
 * lookups; they are trimmed and limited to letters, digits, {@code _},
 * {@code -} and {@code .}. The region's {@link #bounds()} are always
 * canonicalised by {@link RegionBounds}.</p>
 */
public record WorldRegion(
        String name,
        ResourceKey<Level> dimension,
        RegionBounds bounds,
        boolean enabled,
        RegionAttributes attributes,
        RegionTickSettings tickSettings
) {
    /** Maximum accepted region-name length. */
    public static final int MAX_NAME_LENGTH = 64;
    private static final Pattern NAME_PATTERN = Pattern.compile("[A-Za-z0-9_.-]+");

    public WorldRegion {
        name = validateName(name);
        Objects.requireNonNull(dimension, "dimension");
        Objects.requireNonNull(bounds, "bounds");
        attributes = attributes == null ? RegionAttributes.EMPTY : attributes;
        tickSettings = tickSettings == null ? RegionTickSettings.DEFAULT : tickSettings;
    }

    /** Creates an enabled region with default attributes and tick settings. */
    public static WorldRegion create(String name, ResourceKey<Level> dimension, RegionBounds bounds) {
        return new WorldRegion(name, dimension, bounds, true,
                RegionAttributes.EMPTY, RegionTickSettings.DEFAULT);
    }

    /** Trims and validates a region name. */
    public static String validateName(String name) {
        Objects.requireNonNull(name, "name");
        final String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("region name must not be blank");
        }
        if (trimmed.length() > MAX_NAME_LENGTH) {
            throw new IllegalArgumentException(
                    "region name must be at most " + MAX_NAME_LENGTH + " characters: " + trimmed);
        }
        if (!NAME_PATTERN.matcher(trimmed).matches()) {
            throw new IllegalArgumentException(
                    "region name may only contain letters, digits, '_', '-' and '.': " + trimmed);
        }
        return trimmed;
    }

    public WorldRegion withName(String value) {
        return new WorldRegion(value, dimension, bounds, enabled, attributes, tickSettings);
    }

    public WorldRegion withBounds(RegionBounds value) {
        return new WorldRegion(name, dimension, value, enabled, attributes, tickSettings);
    }

    public WorldRegion withEnabled(boolean value) {
        return new WorldRegion(name, dimension, bounds, value, attributes, tickSettings);
    }

    public WorldRegion withAttributes(RegionAttributes value) {
        return new WorldRegion(name, dimension, bounds, enabled, value, tickSettings);
    }

    public WorldRegion withTickSettings(RegionTickSettings value) {
        return new WorldRegion(name, dimension, bounds, enabled, attributes, value);
    }

    /** Serialises this region as an NBT compound. */
    public CompoundTag toTag() {
        final CompoundTag tag = new CompoundTag();
        tag.putString("Name", name);
        tag.putString("Dimension", dimension.identifier().toString());
        tag.put("Bounds", bounds.toTag());
        tag.putBoolean("Enabled", enabled);
        if (!attributes.isEmpty()) {
            tag.put("Attributes", attributes.toTag());
        }
        tag.put("TickSettings", tickSettings.toTag());
        return tag;
    }

    /** Reads a region previously produced by {@link #toTag()}. */
    public static WorldRegion fromTag(CompoundTag tag) {
        Objects.requireNonNull(tag, "tag");
        final Identifier dimensionId = Identifier.tryParse(tag.getStringOr("Dimension", ""));
        if (dimensionId == null) {
            throw new IllegalArgumentException("region has no valid Dimension");
        }
        final ResourceKey<Level> dimension = ResourceKey.create(Registries.DIMENSION, dimensionId);
        return new WorldRegion(
                tag.getStringOr("Name", ""),
                dimension,
                RegionBounds.fromTag(tag.getCompoundOrEmpty("Bounds")),
                tag.getBooleanOr("Enabled", true),
                RegionAttributes.fromTag(tag.getCompoundOrEmpty("Attributes")),
                RegionTickSettings.fromTag(tag.getCompoundOrEmpty("TickSettings")));
    }

    /** Compact command-friendly summary. */
    public String describe() {
        return name + " " + dimension.identifier() + " " + bounds.describe()
                + " enabled=" + enabled
                + " ticks=" + tickSettings.intervalTicks()
                + " auto=" + tickSettings.autoTick()
                + " random=" + tickSettings.randomTicks();
    }
}
