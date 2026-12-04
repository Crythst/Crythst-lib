package io.mikaple.crythst.api.world;

import net.minecraft.nbt.CompoundTag;

import java.util.Objects;

/**
 * Per-region tick policy.
 *
 * <p>The first version of the runtime implements <strong>random chunk
 * ticks</strong> only. {@code blockTicks}, {@code fluidTicks} and
 * {@code blockEntityTicks} are carried so commands and add-ons can express
 * intent, but they are currently reserved: vanilla still owns scheduled block,
 * fluid and block-entity ticking and Crythst does not double-drive it. See
 * {@code RegionTickService} for the exact semantics.</p>
 *
 * <p>Automatic ticking is opt-in. {@link #DEFAULT} has {@code autoTick=false}
 * and all tick kinds disabled; creating a region therefore never starts
 * background work by accident. Manual {@code tickNow} calls ignore
 * {@code autoTick} and always run the region pass.</p>
 *
 * @param intervalTicks      minimum game ticks between automatic passes
 * @param autoTick           whether the server tick hook may tick this region
 * @param randomTicks        run random block/fluid ticks in intersecting chunks
 * @param blockTicks         reserved: apply scheduled block ticks for the region
 * @param fluidTicks         reserved: apply scheduled fluid ticks for the region
 * @param blockEntityTicks   reserved: tick block entities inside the region
 * @param maxChunksPerTick   upper bound on chunks visited by one pass
 */
public record RegionTickSettings(
        int intervalTicks,
        boolean autoTick,
        boolean randomTicks,
        boolean blockTicks,
        boolean fluidTicks,
        boolean blockEntityTicks,
        int maxChunksPerTick
) {
    /** Safe defaults: no automatic work, one chunk per explicit pass. */
    public static final RegionTickSettings DEFAULT =
            new RegionTickSettings(20, false, false, false, false, false, 1);

    public RegionTickSettings {
        if (intervalTicks < 1) {
            throw new IllegalArgumentException("intervalTicks must be at least 1: " + intervalTicks);
        }
        if (maxChunksPerTick < 1) {
            throw new IllegalArgumentException(
                    "maxChunksPerTick must be at least 1: " + maxChunksPerTick);
        }
    }

    public static RegionTickSettings defaults() {
        return DEFAULT;
    }

    /** Whether any tick kind that the runtime can execute is enabled. */
    public boolean hasExecutableWork() {
        return randomTicks;
    }

    /** Whether automatic ticking is enabled and at least one tick kind is requested. */
    public boolean hasAutomaticWork() {
        return autoTick && (randomTicks || blockTicks || fluidTicks || blockEntityTicks);
    }

    public RegionTickSettings withIntervalTicks(int value) {
        return new RegionTickSettings(value, autoTick, randomTicks, blockTicks,
                fluidTicks, blockEntityTicks, maxChunksPerTick);
    }

    public RegionTickSettings withAutoTick(boolean value) {
        return new RegionTickSettings(intervalTicks, value, randomTicks, blockTicks,
                fluidTicks, blockEntityTicks, maxChunksPerTick);
    }

    public RegionTickSettings withRandomTicks(boolean value) {
        return new RegionTickSettings(intervalTicks, autoTick, value, blockTicks,
                fluidTicks, blockEntityTicks, maxChunksPerTick);
    }

    public RegionTickSettings withBlockTicks(boolean value) {
        return new RegionTickSettings(intervalTicks, autoTick, randomTicks, value,
                fluidTicks, blockEntityTicks, maxChunksPerTick);
    }

    public RegionTickSettings withFluidTicks(boolean value) {
        return new RegionTickSettings(intervalTicks, autoTick, randomTicks, blockTicks,
                value, blockEntityTicks, maxChunksPerTick);
    }

    public RegionTickSettings withBlockEntityTicks(boolean value) {
        return new RegionTickSettings(intervalTicks, autoTick, randomTicks, blockTicks,
                fluidTicks, value, maxChunksPerTick);
    }

    public RegionTickSettings withMaxChunksPerTick(int value) {
        return new RegionTickSettings(intervalTicks, autoTick, randomTicks, blockTicks,
                fluidTicks, blockEntityTicks, value);
    }

    /** Serialises the settings as an NBT compound. */
    public CompoundTag toTag() {
        final CompoundTag tag = new CompoundTag();
        tag.putInt("IntervalTicks", intervalTicks);
        tag.putBoolean("AutoTick", autoTick);
        tag.putBoolean("RandomTicks", randomTicks);
        tag.putBoolean("BlockTicks", blockTicks);
        tag.putBoolean("FluidTicks", fluidTicks);
        tag.putBoolean("BlockEntityTicks", blockEntityTicks);
        tag.putInt("MaxChunksPerTick", maxChunksPerTick);
        return tag;
    }

    /** Reads settings previously produced by {@link #toTag()}. */
    public static RegionTickSettings fromTag(CompoundTag tag) {
        Objects.requireNonNull(tag, "tag");
        return new RegionTickSettings(
                tag.getIntOr("IntervalTicks", DEFAULT.intervalTicks),
                tag.getBooleanOr("AutoTick", DEFAULT.autoTick),
                tag.getBooleanOr("RandomTicks", DEFAULT.randomTicks),
                tag.getBooleanOr("BlockTicks", DEFAULT.blockTicks),
                tag.getBooleanOr("FluidTicks", DEFAULT.fluidTicks),
                tag.getBooleanOr("BlockEntityTicks", DEFAULT.blockEntityTicks),
                tag.getIntOr("MaxChunksPerTick", DEFAULT.maxChunksPerTick));
    }
}
