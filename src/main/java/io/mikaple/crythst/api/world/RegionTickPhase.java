package io.mikaple.crythst.api.world;

import java.util.Locale;
import java.util.Optional;

/**
 * One kind of work that a region micro-step can execute.
 *
 * <p>The phase list is deliberately explicit so a micro plan can reorder work
 * that vanilla would otherwise do in a fixed order. {@link #executable()} is
 * {@code false} for phases the runtime does not own yet: scheduled block and
 * fluid ticks remain vanilla-global, so routing them through a region
 * micro-step would double-drive them. Those phases are still accepted by
 * commands so a plan can document intent and gain behaviour in a later
 * version.</p>
 */
public enum RegionTickPhase {
    /** Tick non-player entities whose block position is inside the region. */
    ENTITY("entity", true),
    /** Tick block entities in the region's loaded chunks. */
    BLOCK_ENTITY("block_entity", true),
    /** Run vanilla random block/fluid ticks for the region's chunks. */
    RANDOM("random", true),
    /** Reserved: scheduled block ticks are still owned by vanilla. */
    BLOCK("block", false),
    /** Reserved: scheduled fluid ticks are still owned by vanilla. */
    FLUID("fluid", false);

    private final String id;
    private final boolean executable;

    RegionTickPhase(String id, boolean executable) {
        this.id = id;
        this.executable = executable;
    }

    /** Stable command/NBT id. */
    public String id() {
        return id;
    }

    /** Whether the region runtime can actually execute this phase. */
    public boolean executable() {
        return executable;
    }

    /** Parses a command id such as {@code block_entity}; case-insensitive. */
    public static Optional<RegionTickPhase> byId(String value) {
        if (value == null) {
            return Optional.empty();
        }
        final String normalized = value.trim().toLowerCase(Locale.ROOT);
        for (RegionTickPhase phase : values()) {
            if (phase.id.equals(normalized)) {
                return Optional.of(phase);
            }
        }
        return Optional.empty();
    }

    /** Parses a command id, throwing for an unknown phase. */
    public static RegionTickPhase parse(String value) {
        return byId(value).orElseThrow(() -> new IllegalArgumentException(
                "unknown region tick phase: " + value));
    }
}
