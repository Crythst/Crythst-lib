package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import io.mikaple.crythst.api.world.RegionBounds;
import io.mikaple.crythst.api.world.RegionTickSettings;
import io.mikaple.crythst.api.world.WorldRegion;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.gamerules.GameRules;

import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Bounded region tick pass.
 *
 * <h2>Semantics</h2>
 * <ul>
 *   <li>The service registers one {@link ServerTickEvents#END_LEVEL_TICK}
 *       callback in {@link WorldModule#register()}. It runs on the server
 *       thread only.</li>
 *   <li>A region is ticked automatically only when it is enabled,
 *       {@link RegionTickSettings#autoTick()} is true, at least one tick kind
 *       is requested, and {@code intervalTicks} have elapsed since the last
 *       pass. A newly observed region records the current game time and waits
 *       one full interval instead of ticking immediately.</li>
 *   <li>The first version executes <strong>random ticks</strong> by calling
 *       {@link ServerLevel#tickChunk(LevelChunk, int)} on a bounded, rotating
 *       selection of loaded chunks that overlap the region. This also runs
 *       vanilla's precipitation step for those chunks, exactly like a normal
 *       chunk tick.</li>
 *   <li>{@code blockTicks}, {@code fluidTicks} and {@code blockEntityTicks}
 *       are reserved. Vanilla continues to own scheduled block/fluid ticks and
 *       block-entity tickers globally; Crythst deliberately does not duplicate
 *       them. Enabling those flags does not currently add work.</li>
 *   <li>Chunks are selected with {@code getChunkNow}, so unloaded chunks are
 *       skipped rather than loaded. {@code maxChunksPerTick} bounds each pass,
 *       and a rotating cursor prevents the same first chunks from always being
 *       chosen.</li>
 *   <li>{@link #tickNow(WorldRuntime, WorldRegion)} is an explicit pass: it
 *       ignores the interval and auto-tick flag, and it advances the stored
 *       clock so the next automatic pass is one interval later. This avoids a
 *       command-triggered tick being followed immediately by the regular one.</li>
 * </ul>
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
        ServerTickEvents.START_LEVEL_TICK.register(RegionTickService::beginStepTicks);
        ServerTickEvents.END_LEVEL_TICK.register(RegionTickService::tickLevel);
        Crythst.LOGGER.info("Crythst region tick service registered (random ticks are opt-in)");
    }

    /**
     * Start-of-level hook: marks exactly the requested frozen step regions as
     * unfrozen for this one vanilla level tick, so step advances the same
     * block/fluid/block-entity/entity work as a normal tick.
     */
    public static void beginStepTicks(ServerLevel level) {
        if (!CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)) {
            return;
        }
        final WorldRuntime runtime = WorldRuntime.get(level);
        for (WorldRegion region : runtime.regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickControl control = runtime.tickControl(region.name());
            if (control.frozen()) {
                if (control.stepTicks() > 0) {
                    if (control.microEnabled()) {
                        // Micro mode advances one slice at END_LEVEL_TICK.
                        // Unfreezing the whole vanilla tick here would defeat
                        // the sub-tick ordering.
                        continue;
                    }
                    control.beginStepTick();
                    control.consumeStep();
                }
            } else {
                control.beginRateTick();
            }
        }
    }

    /** End-of-level hook; also usable directly from tests. */
    public static void tickLevel(ServerLevel level) {
        if (!CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)) {
            return;
        }
        Objects.requireNonNull(level, "level");
        final WorldRuntime runtime = WorldRuntime.get(level);
        for (WorldRegion region : runtime.regions()) {
            if (!region.enabled()) {
                continue;
            }
            final RegionTickSettings settings = region.tickSettings();
            final RegionTickControl control = runtime.tickControl(region.name());
            if (control.steppingThisTick()) {
                // The vanilla level tick already ran the requested step pass.
                control.endStepTick();
                continue;
            }
            if (control.frozen() && control.microEnabled() && control.stepTicks() > 0) {
                // Micro mode: consume one requested step and run only the
                // phases scheduled for this sub-tick.
                control.consumeStep();
                microStepNow(runtime, region);
                continue;
            }
            final boolean suspended = control.suspendedThisTick();
            control.endRateTick();
            if (suspended || !settings.hasExecutableWork() || control.frozen()) {
                continue;
            }
            if (control.sprintTicks() > 0) {
                // Vanilla already ran the gated normal tick; sprint adds one
                // extra region random-tick pass per server tick. Full extra
                // level ticks are not replayed.
                control.consumeSprint();
                tickNow(runtime, region, randomTickSpeed(level));
            }
        }
    }

    /** Explicit pass using the level's current random-tick game rule. */
    public static TickResult tickNow(WorldRuntime runtime, WorldRegion region) {
        Objects.requireNonNull(runtime, "runtime");
        return tickNow(runtime, region, randomTickSpeed(runtime.level()));
    }

    /**
     * Explicit pass using an explicit random-tick speed. This always advances
     * the region clock, even when no executable tick kind is enabled.
     */
    public static TickResult tickNow(WorldRuntime runtime, WorldRegion region,
                                     int randomTickSpeed) {
        Objects.requireNonNull(runtime, "runtime");
        Objects.requireNonNull(region, "region");
        final ServerLevel level = runtime.level();
        if (level.getServer() != null && !level.getServer().isSameThread()) {
            throw new IllegalStateException("region ticks must run on the server thread");
        }
        final WorldRegion registered = runtime.region(region.name()).orElseThrow(
                () -> new IllegalArgumentException("region is not registered: " + region.name()));

        final long started = System.nanoTime();
        final long now = level.getGameTime();
        final RegionTickSettings settings = registered.tickSettings();
        final RegionBounds bounds = registered.bounds();
        final long totalChunks = bounds.chunkCount();
        final int budget = (int) Math.min(totalChunks, settings.maxChunksPerTick());
        final int speed = Math.max(0, randomTickSpeed);
        final WorldRuntime.RegionClock clock = runtime.clock(region.name());
        final RegionTickControl control = runtime.tickControl(registered.name());

        if (control.microEnabled()) {
            // Manual passes in micro mode advance exactly one sub-tick.
            final RegionMicroExecutor.MicroResult micro =
                    executeMicroStep(runtime, registered, control, speed);
            return new TickResult(registered.name(), micro.randomChunks(), budget, speed,
                    budget < totalChunks, micro.unloadedChunks(), micro.summary(),
                    micro.startedNanos());
        }

        if (!settings.hasExecutableWork() || budget <= 0) {
            runtime.setClock(registered.name(),
                    new WorldRuntime.RegionClock(now, clock.chunkCursor()));
            return new TickResult(registered.name(), 0, budget, speed, false, 0,
                    "no executable tick kind (randomTicks is disabled)", started);
        }

        final long start = Math.floorMod(clock.chunkCursor(), totalChunks);
        final int chunksX = bounds.chunkCountX();
        int ticked = 0;
        int unloaded = 0;
        for (int i = 0; i < budget; i++) {
            final long index = (start + i) % totalChunks;
            final int chunkX = bounds.chunkMinX() + (int) (index % chunksX);
            final int chunkZ = bounds.chunkMinZ() + (int) (index / chunksX);
            final LevelChunk chunk = level.getChunkSource().getChunkNow(chunkX, chunkZ);
            if (chunk == null) {
                unloaded++;
                continue;
            }
            if (settings.randomTicks()) {
                try (RegionTickHooks.Guard ignored = RegionTickHooks.forcedTick()) {
                    level.tickChunk(chunk, speed);
                }
                ticked++;
            }
        }

        final long nextCursor = (start + budget) % totalChunks;
        runtime.setClock(registered.name(), new WorldRuntime.RegionClock(now, nextCursor));
        final String note = settings.randomTicks()
                ? (unloaded == 0 ? "random chunk ticks" : "random chunk ticks; skipped unloaded chunks")
                : "no executable tick kind (randomTicks is disabled)";
        return new TickResult(registered.name(), ticked, budget, speed,
                budget < totalChunks, unloaded, note, started);
    }

    /** Whether {@code /regiontick micro step} is allowed for a region. */
    public static RegionMicroExecutor.MicroResult microStepNow(WorldRuntime runtime,
                                                               WorldRegion region) {
        Objects.requireNonNull(runtime, "runtime");
        Objects.requireNonNull(region, "region");
        final ServerLevel level = runtime.level();
        if (level.getServer() != null && !level.getServer().isSameThread()) {
            throw new IllegalStateException("region micro-steps must run on the server thread");
        }
        final WorldRegion registered = runtime.region(region.name()).orElseThrow(
                () -> new IllegalArgumentException("region is not registered: " + region.name()));
        final RegionTickControl control = runtime.tickControl(registered.name());
        if (!control.microEnabled()) {
            throw new IllegalStateException("region " + registered.name()
                    + " has no micro plan; use /regiontick " + registered.name()
                    + " micro on");
        }
        return executeMicroStep(runtime, registered, control,
                randomTickSpeed(level));
    }

    private static RegionMicroExecutor.MicroResult executeMicroStep(
            WorldRuntime runtime, WorldRegion region, RegionTickControl control,
            int randomTickSpeed) {
        final WorldRuntime.RegionClock clock = runtime.clock(region.name());
        final int step = control.takeMicroStep();
        final RegionMicroExecutor.MicroResult result = RegionMicroExecutor.execute(
                runtime, region, control, step, randomTickSpeed, clock.chunkCursor());
        control.lastMicroResult(result.summary());
        runtime.setClock(region.name(), new WorldRuntime.RegionClock(
                runtime.level().getGameTime(), result.nextCursor()));
        return result;
    }

    /** Reads the level's {@code randomTickSpeed} game rule. */
    public static int randomTickSpeed(ServerLevel level) {
        return level.getGameRules().get(GameRules.RANDOM_TICK_SPEED);
    }

    /**
     * Result of one explicit or automatic region pass.
     *
     * @param regionName     region that ran
     * @param chunksTicked   loaded chunks passed to {@code tickChunk}
     * @param chunkBudget    chunks selected for this pass
     * @param randomTickSpeed speed passed to vanilla
     * @param limited        whether the region has more chunks than this pass budget
     * @param unloadedChunks selected chunks skipped because they were not loaded
     * @param note           human-readable semantics note
     * @param startedNanos   internal start timestamp used to compute elapsed time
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
