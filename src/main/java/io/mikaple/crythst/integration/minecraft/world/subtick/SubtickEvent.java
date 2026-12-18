package io.mikaple.crythst.integration.minecraft.world.subtick;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

import java.util.Objects;

/**
 * One live block-update/subtick event observed while the manager executed a
 * region tick.
 *
 * @param gameTime level game time (or controlled virtual tick) of the step
 * @param sequence zero-based order within that step
 * @param kind     update category
 * @param pos      position being updated
 * @param source   related neighbour position for shape updates, otherwise null
 * @param subject  the {@link Block} or {@link Fluid} involved, for display
 * @param phase    execution phase id, derived from the kind by default
 * @param depth    recursion depth for updates that carry one, otherwise 0
 * @param detail   compact kind-specific metadata, never null
 */
public record SubtickEvent(long gameTime, int sequence, SubtickKind kind,
                           BlockPos pos, BlockPos source, Object subject,
                           String phase, int depth, String detail) {
    public SubtickEvent {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(pos, "pos");
        phase = phase == null || phase.isEmpty() ? kind.phaseId() : phase;
        detail = detail == null ? "" : detail;
    }

    /** Convenience constructor using the kind's phase and no extra metadata. */
    public SubtickEvent(long gameTime, int sequence, SubtickKind kind,
                        BlockPos pos, BlockPos source, Object subject) {
        this(gameTime, sequence, kind, pos, source, subject, kind.phaseId(), 0, "");
    }

    /** Registry id of the subject for command feedback and client labels. */
    public String subjectId() {
        if (subject instanceof Block block) {
            return BuiltInRegistries.BLOCK.getKey(block).toString();
        }
        if (subject instanceof Fluid fluid) {
            return BuiltInRegistries.FLUID.getKey(fluid).toString();
        }
        if (subject instanceof EntityType<?> type) {
            return BuiltInRegistries.ENTITY_TYPE.getKey(type).toString();
        }
        return String.valueOf(subject);
    }

    /** Compact command line: {@code #12 neighbor (1,64,3) minecraft:stone}. */
    public String describe() {
        return "#" + sequence + " " + kind.id() + " " + describeBody();
    }

    /** Position, subject and source without the leading sequence/type. */
    public String describeBody() {
        final StringBuilder builder = new StringBuilder();
        builder.append('(').append(pos.getX()).append(',')
                .append(pos.getY()).append(',')
                .append(pos.getZ()).append(')')
                .append(' ').append(subjectId());
        if (source != null) {
            builder.append(" from (")
                    .append(source.getX()).append(',')
                    .append(source.getY()).append(',')
                    .append(source.getZ()).append(')');
        }
        return builder.toString();
    }
}
