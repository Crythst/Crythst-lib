package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.api.world.WorldRegion;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded region tick lifecycle bridge.
 *
 * <p>The actual region tick ownership lives in each level's
 * {@link RegionTickManager}, instantiated by {@link WorldRuntime}. This class
 * only wires Fabric level-tick callbacks and exposes compatibility helpers for
 * explicit random passes.</p>
 */
public final class RegionTickService {
    private static final AtomicBoolean REGISTERED = new AtomicBoolean();

    private RegionTickService() {
    }

    /** Idempotent Fabric lifecycle registration. */
    public static void register() {
        if (!REGISTERED.compareAndSet(false, true)) {
            return;
        }
        ServerTickEvents.START_LEVEL_TICK.register(RegionTickService::beginLevelTick);
        ServerTickEvents.END_LEVEL_TICK.register(RegionTickService::tickLevel);
        Crythst.LOGGER.info("Crythst region tick service registered (random ticks are opt-in)");
    }

    /** Start-of-level hook; delegates to the level's tick manager. */
    public static void beginLevelTick(ServerLevel level) {
        if (!CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)) {
            return;
        }
        WorldRuntime.get(level).tickManager().beginLevelTick(level);
    }

    /** End-of-level hook; also usable directly from tests. */
    public static void tickLevel(ServerLevel level) {
        if (!CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)) {
            return;
        }
        Objects.requireNonNull(level, "level");
        WorldRuntime.get(level).tickManager().endLevelTick(level);
    }

    /** Explicit random pass using the level's current random-tick game rule. */
    public static TickResult tickNow(WorldRuntime runtime, WorldRegion region) {
        Objects.requireNonNull(runtime, "runtime");
        return tickNow(runtime, region, randomTickSpeed(runtime.level()));
    }

    /** Explicit random pass using an explicit random-tick speed. */
    public static TickResult tickNow(WorldRuntime runtime, WorldRegion region,
                                     int randomTickSpeed) {
        Objects.requireNonNull(runtime, "runtime");
        Objects.requireNonNull(region, "region");
        return runtime.tickManager().tickNow(region, randomTickSpeed);
    }

    /** Reads the level's {@code randomTickSpeed} game rule. */
    public static int randomTickSpeed(ServerLevel level) {
        return level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
    }

    /**
     * Result of one explicit or automatic region pass.
     */
    public record TickResult(String regionName, int chunksTicked, int chunkBudget,
                             int randomTickSpeed, boolean limited, int unloadedChunks,
                             String note, long startedNanos) {
        public TickResult {
            Objects.requireNonNull(regionName, "regionName");
            note = note == null ? "" : note;
        }

        public double elapsedMillis() {
            return (System.nanoTime() - startedNanos) / 1_000_000.0;
        }

        public String summary() {
            return "region=" + regionName
                    + " chunks=" + chunksTicked + "/" + chunkBudget
                    + " randomTickSpeed=" + randomTickSpeed
                    + " unloaded=" + unloadedChunks
                    + (limited ? " limited" : "")
                    + " (" + note + ")"
                    + String.format(java.util.Locale.ROOT, " %.2fms", elapsedMillis());
        }
    }
}
