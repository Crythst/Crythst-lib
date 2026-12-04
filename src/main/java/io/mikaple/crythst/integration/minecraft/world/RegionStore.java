package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.world.RegionAttributes;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldRegion;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.Identifier;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Per-level persisted region definitions.
 *
 * <p>The data file is {@code <world>/data/crythst/world_regions.dat} and is
 * attached to the level's vanilla {@code SavedDataStorage}. Every mutation
 * calls {@link #setDirty()}, so regions survive a normal server save/restart.
 * The store is intentionally a plain in-memory map guarded by the server
 * thread; callers must not mutate it from another thread.</p>
 *
 * <p>Names are the primary key. {@link #create(WorldRegion)} fails if a name is
 * already present; {@link #put(WorldRegion)} is the explicit upsert used by
 * attribute/enable/tick updates.</p>
 */
public final class RegionStore extends SavedData {
    /** Data file id: {@code crythst:world_regions}. */
    public static final Identifier ID =
            Identifier.fromNamespaceAndPath(Crythst.MOD_ID, "world_regions");
    /** Current on-disk format version. */
    public static final int FORMAT_VERSION = 1;

    public static final SavedDataType<RegionStore> TYPE = new SavedDataType<>(
            ID,
            RegionStore::new,
            CompoundTag.CODEC.xmap(RegionStore::new, RegionStore::toTag),
            DataFixTypes.LEVEL);

    private final Map<String, WorldRegion> regions = new LinkedHashMap<>();

    public RegionStore() {
    }

    private RegionStore(CompoundTag root) {
        final ListTag list = root.getListOrEmpty("Regions");
        for (int i = 0; i < list.size(); i++) {
            final CompoundTag entry = list.getCompoundOrEmpty(i);
            try {
                final WorldRegion region = WorldRegion.fromTag(entry);
                regions.put(region.name(), region);
            } catch (RuntimeException error) {
                Crythst.LOGGER.warn("Skipping invalid world region entry #{}", i, error);
            }
        }
    }

    /** Immutable NBT snapshot for the saved-data codec. */
    public CompoundTag toTag() {
        final CompoundTag root = new CompoundTag();
        root.putInt("Version", FORMAT_VERSION);
        final ListTag list = new ListTag();
        for (WorldRegion region : regions.values()) {
            list.add(region.toTag());
        }
        root.put("Regions", list);
        return root;
    }

    /** Adds a new region. Throws when the name already exists. */
    public WorldRegion create(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        if (regions.containsKey(region.name())) {
            throw new IllegalArgumentException(
                    "region already exists: " + region.name());
        }
        regions.put(region.name(), region);
        setDirty();
        return region;
    }

    /** Adds or replaces a region, returning the previous definition if any. */
    public Optional<WorldRegion> put(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        final WorldRegion previous = regions.put(region.name(), region);
        setDirty();
        return Optional.ofNullable(previous);
    }

    /** Replaces an existing region. Returns false when the name is unknown. */
    public boolean replace(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        if (!regions.containsKey(region.name())) {
            return false;
        }
        regions.put(region.name(), region);
        setDirty();
        return true;
    }

    /** Removes a region by name. */
    public boolean remove(String name) {
        if (name == null) {
            return false;
        }
        final WorldRegion removed = regions.remove(name);
        if (removed == null) {
            return false;
        }
        setDirty();
        return true;
    }

    /** Looks up a region by exact name. */
    public Optional<WorldRegion> get(String name) {
        return name == null ? Optional.empty() : Optional.ofNullable(regions.get(name));
    }

    /** Whether a region with the exact name exists. */
    public boolean contains(String name) {
        return name != null && regions.containsKey(name);
    }

    /** Regions sorted by name for stable command output. */
    public List<WorldRegion> regions() {
        final List<WorldRegion> copy = new ArrayList<>(regions.values());
        copy.sort(Comparator.comparing(WorldRegion::name));
        return List.copyOf(copy);
    }

    /** Names sorted alphabetically. */
    public List<String> names() {
        final List<String> names = new ArrayList<>(regions.keySet());
        names.sort(String::compareTo);
        return List.copyOf(names);
    }

    public int size() {
        return regions.size();
    }

    public boolean isEmpty() {
        return regions.isEmpty();
    }

    /** Removes every region and marks the store dirty. */
    public void clear() {
        if (regions.isEmpty()) {
            return;
        }
        regions.clear();
        setDirty();
    }

    /** Convenience update: enable/disable an existing region. */
    public Optional<WorldRegion> setEnabled(String name, boolean enabled) {
        return get(name).map(region -> {
            final WorldRegion updated = region.withEnabled(enabled);
            regions.put(updated.name(), updated);
            setDirty();
            return updated;
        });
    }

    /** Convenience update: replace attributes of an existing region. */
    public Optional<WorldRegion> setAttributes(String name, RegionAttributes attributes) {
        return get(name).map(region -> {
            final WorldRegion updated = region.withAttributes(attributes);
            regions.put(updated.name(), updated);
            setDirty();
            return updated;
        });
    }

    /** Convenience update: replace tick settings of an existing region. */
    public Optional<WorldRegion> setTickSettings(String name, RegionTickSettings settings) {
        return get(name).map(region -> {
            final WorldRegion updated = region.withTickSettings(settings);
            regions.put(updated.name(), updated);
            setDirty();
            return updated;
        });
    }

    /** Convenience update: replace bounds of an existing region. */
    public Optional<WorldRegion> setBounds(String name, RegionBounds bounds) {
        return get(name).map(region -> {
            final WorldRegion updated = region.withBounds(bounds);
            regions.put(updated.name(), updated);
            setDirty();
            return updated;
        });
    }
}
