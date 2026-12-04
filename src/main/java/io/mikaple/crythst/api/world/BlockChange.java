package io.mikaple.crythst.api.world;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.Objects;

/**
 * One immutable block change in a batch handed to a {@link WorldEditBackend}.
 *
 * <p>{@code pos} is always an absolute world position. {@code previousState}
 * is optional context captured by the editor before the batch was built; a
 * backend may use it to skip no-ops, but the live world remains authoritative.
 * {@code blockEntityData}, when present, is a defensive copy of full block
 * entity NBT that a backend must load only when
 * {@link WorldEditOptions#updateBlockEntities()} is true.</p>
 */
public record BlockChange(
        BlockPos pos,
        BlockState state,
        @Nullable CompoundTag blockEntityData,
        @Nullable BlockState previousState
) {
    public BlockChange {
        Objects.requireNonNull(pos, "pos");
        Objects.requireNonNull(state, "state");
        pos = pos.immutable();
        blockEntityData = blockEntityData == null ? null : blockEntityData.copy();
    }

    /** State-only change. */
    public static BlockChange of(BlockPos pos, BlockState state) {
        return new BlockChange(pos, state, null, null);
    }

    /** State change with optional block-entity data and previous state. */
    public static BlockChange of(BlockPos pos, BlockState state,
                                 @Nullable CompoundTag blockEntityData,
                                 @Nullable BlockState previousState) {
        return new BlockChange(pos, state, blockEntityData, previousState);
    }

    /** Returns a copy of the block-entity NBT, or {@code null}. */
    @Override
    public @Nullable CompoundTag blockEntityData() {
        return blockEntityData == null ? null : blockEntityData.copy();
    }

    public boolean hasBlockEntityData() {
        return blockEntityData != null;
    }
}
