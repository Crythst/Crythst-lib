package io.mikaple.crythst.integration.minecraft.world;

import io.mikaple.crythst.api.module.CrythstModule;
import io.mikaple.crythst.api.module.CrythstModules;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;

/**
 * Narrow, mixin-safe freeze checks for the world runtime.
 *
 * <p>The explicit region tick pass uses {@link #forcedTick()} to bypass the
 * freeze guard; otherwise a frozen region could never execute a {@code step}
 * command.</p>
 */
public final class RegionTickHooks {
    private static final ThreadLocal<Boolean> FORCED = ThreadLocal.withInitial(() -> false);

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
