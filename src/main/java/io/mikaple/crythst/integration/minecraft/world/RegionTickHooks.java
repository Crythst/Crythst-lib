package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.ticks.ScheduledTick;

/**
 * Narrow, mixin-safe freeze checks for the world runtime.
 *
 * <p>The explicit region tick pass uses {@link #forcedTick()} to bypass the
 * freeze guard; otherwise a frozen region could never execute a {@code step}
 * command.</p>
 */
public final class RegionTickHooks {
    private static final ThreadLocal<Boolean> FORCED = ThreadLocal.withInitial(() -> false);
    private static final ThreadLocal<ControlledGameTime> CONTROLLED_GAME_TIME =
            new ThreadLocal<>();
    private static final ThreadLocal<ScheduledTick<?>> CURRENT_SCHEDULED_TICK =
            new ThreadLocal<>();

    private RegionTickHooks() {
    }

    /** Whether block logic at {@code pos} is frozen. */
    public static boolean isFrozen(Level level, BlockPos pos) {
        return !forced()
                && level instanceof ServerLevel serverLevel
                && CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)
                && WorldRuntime.get(serverLevel).isFrozenAt(
                        pos.getX(), pos.getY(), pos.getZ());
    }

    /** Whether a chunk's random/precipitation tick is frozen. */
    public static boolean isFrozenChunk(ServerLevel level, int chunkX, int chunkZ) {
        return !forced()
                && CrythstModules.isEnabled(CrythstModule.WORLD_RUNTIME)
                && WorldRuntime.get(level).isFrozenChunk(chunkX, chunkZ);
    }

    /** Allows one explicit region pass to run while the region is frozen. */
    public static Guard forcedTick() {
        final boolean previous = FORCED.get();
        FORCED.set(true);
        return () -> FORCED.set(previous);
    }

    /**
     * Makes {@code level.getGameTime()} report the controlled tick time for
     * the duration of one region update/tick. Vanilla block logic (scheduled
     * tick delays, piston tick bookkeeping, ...) must see one coherent game
     * time per controlled tick even when autostep spreads that tick's updates
     * across many real server ticks.
     */
    public static Guard controlledGameTime(Level level, long gameTime) {
        final ControlledGameTime previous = CONTROLLED_GAME_TIME.get();
        CONTROLLED_GAME_TIME.set(new ControlledGameTime(level, gameTime));
        return () -> {
            if (previous == null) {
                CONTROLLED_GAME_TIME.remove();
            } else {
                CONTROLLED_GAME_TIME.set(previous);
            }
        };
    }

    /** Controlled game time for {@code level}, or {@code null} when inactive. */
    public static Long controlledGameTime(LevelAccessor level) {
        final ControlledGameTime current = CONTROLLED_GAME_TIME.get();
        if (current != null && current.level() == level) {
            return current.gameTime();
        }
        return null;
    }

    /** Remembers the vanilla scheduled tick currently being dispatched. */
    public static void enterScheduledTick(ScheduledTick<?> tick) {
        CURRENT_SCHEDULED_TICK.set(tick);
    }

    /** Clears the current vanilla scheduled tick. */
    public static void exitScheduledTick() {
        CURRENT_SCHEDULED_TICK.remove();
    }

    /** The scheduled tick currently being dispatched by vanilla, if any. */
    public static ScheduledTick<?> currentScheduledTick() {
        return CURRENT_SCHEDULED_TICK.get();
    }

    private record ControlledGameTime(Level level, long gameTime) {
    }

    private static boolean forced() {
        return Boolean.TRUE.equals(FORCED.get());
    }

    /** Restores the previous forced-tick state. */
    @FunctionalInterface
    public interface Guard extends AutoCloseable {
        @Override
        void close();
    }
}
