package io.mikaple.crythst.integration.minecraft.world.blockmicro;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluid;

import java.util.Objects;

/**
 * One observed block update, in vanilla execution order.
 *
 * @param gameTime level game time of the tick that produced it
 * @param sequence zero-based order within that tick
 * @param kind     update category
 * @param pos      position being updated
 * @param source   related neighbour position for shape updates, otherwise null
 * @param subject  the {@link Block} or {@link Fluid} involved, for display
 */
public record BlockUpdateEvent(long gameTime, int sequence, BlockUpdateKind kind,
                               BlockPos pos, BlockPos source, Object subject) {
    public BlockUpdateEvent {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(pos, "pos");
    }

    /** Registry id of the subject for command feedback. */
    public String subjectId() {
        if (subject instanceof Block block) {
            return BuiltInRegistries.BLOCK.getKey(block).toString();
        }
        if (subject instanceof Fluid fluid) {
            return BuiltInRegistries.FLUID.getKey(fluid).toString();
        }
        return String.valueOf(subject);
    }

    /** Compact command line: {@code #12 neighbor (1,64,3) minecraft:stone}. */
    public String describe() {
        final StringBuilder builder = new StringBuilder();
        builder.append('#').append(sequence).append(' ')
                .append(kind.id()).append(' ')
                .append('(').append(pos.getX()).append(',')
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
