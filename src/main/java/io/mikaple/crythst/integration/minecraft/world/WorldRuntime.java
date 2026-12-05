package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.world.FillMode;
import io.mikaple.crythst.api.world.RegionAttributes;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldEditOptions;
import io.mikaple.crythst.api.world.WorldEditResult;
import io.mikaple.crythst.api.world.WorldRegion;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Server-level facade over one dimension's regions, editor and tick clocks.
 *
 * <p>Obtain an instance with {@link #get(ServerLevel)}; the facade is cached per
 * live level and the underlying {@link RegionStore} is the level's saved data.
 * All methods must run on the server thread. The cache is evicted on level
 * unload and server stop by {@link WorldModule}.</p>
 */
public final class WorldRuntime {
    private static final Map<ServerLevel, WorldRuntime> CACHE = new IdentityHashMap<>();

    private final ServerLevel level;
    private final Map<String, RegionClock> clocks = new HashMap<>();
    private final Map<String, RegionTickControl> tickControls = new HashMap<>();
    private RegionStore store;

    private WorldRuntime(ServerLevel level) {
        this.level = level;
    }

    /** Returns the runtime for a live server level. */
    public static WorldRuntime get(ServerLevel level) {
        Objects.requireNonNull(level, "level");
        synchronized (CACHE) {
            return CACHE.computeIfAbsent(level, WorldRuntime::new);
        }
    }

    /** Drops the cached facade for one level, for example after unload. */
    public static void evict(ServerLevel level) {
        if (level == null) {
            return;
        }
        synchronized (CACHE) {
            CACHE.remove(level);
        }
    }

    /** Drops every cached facade, for example on server stop. */
    public static void clearCache() {
        synchronized (CACHE) {
            CACHE.clear();
        }
    }

    public ServerLevel level() {
        return level;
    }

    /** This level's persistent region store. */
    public RegionStore store() {
        if (store == null) {
            store = level.getDataStorage().computeIfAbsent(RegionStore.TYPE);
        }
        return store;
    }

    /** Regions sorted by name. */
    public List<WorldRegion> regions() {
        return store().regions();
    }

    public Optional<WorldRegion> region(String name) {
        return store().get(name);
    }

    /** Creates a region and rejects a dimension mismatch or duplicate name. */
    public WorldRegion create(WorldRegion region) {
        requireSameDimension(region);
        final WorldRegion created = store().create(region);
        clocks.put(created.name(), RegionClock.UNSEEN);
        tickControls.put(created.name(), new RegionTickControl());
        return created;
    }

    /** Creates an enabled region in this level with default attributes and ticks. */
    public WorldRegion create(String name, RegionBounds bounds) {
        return create(WorldRegion.create(name, level.dimension(), bounds));
    }

    /** Adds or replaces a region. */
    public WorldRegion put(WorldRegion region) {
        requireSameDimension(region);
        store().put(region);
        clocks.putIfAbsent(region.name(), RegionClock.UNSEEN);
        tickControls.putIfAbsent(region.name(), new RegionTickControl());
        return region;
    }

    public boolean remove(String name) {
        final boolean removed = store().remove(name);
        if (removed) {
            clocks.remove(name);
            tickControls.remove(name);
        }
        return removed;
    }

    public Optional<WorldRegion> setEnabled(String name, boolean enabled) {
        return store().setEnabled(name, enabled);
    }

    public Optional<WorldRegion> setAttributes(String name, RegionAttributes attributes) {
        return store().setAttributes(name, attributes);
    }

    public Optional<WorldRegion> setTickSettings(String name, RegionTickSettings settings) {
        return store().setTickSettings(name, settings);
    }

    public Optional<WorldRegion> setBounds(String name, RegionBounds bounds) {
        return store().setBounds(name, bounds);
    }

    /** Editor using {@link WorldEditOptions#defaults()}. */
    public WorldEditor editor() {
        return new WorldEditor(level, WorldEditOptions.defaults());
    }

    /** Editor using explicit options. */
    public WorldEditor editor(WorldEditOptions options) {
        return new WorldEditor(level, options);
    }

    public WorldEditResult setBlock(BlockPos pos, BlockState state) {
        return editor().set(pos, state);
    }

    public WorldEditResult fill(RegionBounds bounds, BlockState state, FillMode mode) {
        return editor().fill(bounds, state, mode);
    }

    public WorldEditResult clear(RegionBounds bounds) {
        return editor().clear(bounds);
    }

    public RegionSnapshot copy(RegionBounds bounds) {
        return editor().copy(bounds);
    }

    public WorldEditResult paste(RegionSnapshot snapshot, BlockPos targetMin) {
        return editor().paste(snapshot, targetMin);
    }

    /** Per-region {@code /tick}-style controls. */
    public RegionTickControl tickControl(String name) {
        Objects.requireNonNull(name, "name");
        return tickControls.computeIfAbsent(name, ignored -> new RegionTickControl());
    }

    /** Whether a block position belongs to an enabled frozen region. */
    public boolean isFrozenAt(int x, int y, int z) {
        for (WorldRegion region : regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickControl control = tickControls.get(region.name());
            if (control != null && (control.frozen() || control.suspendedThisTick())
                    && !control.steppingThisTick()
                    && region.bounds().contains(x, y, z)) {
                return true;
            }
        }
        return false;
    }

    /** Whether a chunk column belongs to an enabled frozen region. */
    public boolean isFrozenChunk(int chunkX, int chunkZ) {
        for (WorldRegion region : regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickControl control = tickControls.get(region.name());
            if (control != null && (control.frozen() || control.suspendedThisTick())
                    && !control.steppingThisTick()
                    && region.bounds().containsChunk(chunkX, chunkZ)) {
                return true;
            }
        }
        return false;
    }

    /** Explicitly ticks one region now, ignoring its automatic interval. */
    public RegionTickService.TickResult tickNow(String name) {
        final WorldRegion region = region(name).orElseThrow(
                () -> new IllegalArgumentException("unknown region: " + name));
        return RegionTickService.tickNow(this, region);
    }

    RegionClock clock(String regionName) {
        return clocks.getOrDefault(regionName, RegionClock.UNSEEN);
    }

    void setClock(String regionName, RegionClock clock) {
        clocks.put(regionName, clock);
    }

    private void requireSameDimension(WorldRegion region) {
        Objects.requireNonNull(region, "region");
        if (!level.dimension().equals(region.dimension())) {
            throw new IllegalArgumentException("region " + region.name() + " belongs to "
                    + region.dimension().identifier() + ", not " + level.dimension().identifier());
        }
    }

    /** Per-region automatic tick state. */
    record RegionClock(long lastTick, long chunkCursor) {
        static final RegionClock UNSEEN =
                new RegionClock(io.mikaple.crythst.api.world.RegionTickSchedule.NEVER, 0L);

        RegionClock {
            if (chunkCursor < 0L) {
                throw new IllegalArgumentException("chunkCursor must not be negative");
            }
        }

        RegionClock afterTick(long gameTime, long nextCursor) {
            return new RegionClock(gameTime, nextCursor);
        }
    }
}
