package io.mikaple.crythst.api.world;

import io.mikaple.crythst.Crythst;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.Containers;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueInput;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Built-in fallback backend using vanilla {@link ServerLevel#setBlock}.
 *
 * <p>This class is only selected when no optional provider is installed or
 * available. It is intentionally simple and synchronous: writes happen
 * directly on the server thread, one position at a time. Native modules can
 * replace it with chunk/section batching through {@link WorldEditBackends}.</p>
 *
 * <p>It respects every {@link WorldEditOptions} flag. Block entities are
 * loaded through {@link TagValueInput} only when requested, and the chunk is
 * notified only when client updates are enabled.</p>
 */
public final class VanillaWorldEditBackend implements WorldEditBackend {
    public static final String ID = "vanilla";

    @Override
    public String id() {
        return ID;
    }

    @Override
    public boolean available() {
        return true;
    }

    @Override
    public String description() {
        return "vanilla ServerLevel.setBlock fallback";
    }

    @Override
    public WorldEditResult apply(ServerLevel level, List<BlockChange> changes,
                                 WorldEditOptions options) {
        final long started = System.nanoTime();
        if (level == null) {
            throw new NullPointerException("level");
        }
        if (changes == null) {
            throw new NullPointerException("changes");
        }
        if (options == null) {
            throw new NullPointerException("options");
        }

        long changed = 0;
        long visited = 0;
        long skipped = 0;
        long failed = 0;
        boolean limitReached = changes.size() > options.maxBlocks();
        final int blockLimit = Math.min(changes.size(), options.maxBlocks());
        final Set<Long> touchedChunks = new HashSet<>();

        for (int index = 0; index < blockLimit; index++) {
            final BlockChange change = changes.get(index);
            final BlockPos pos = change.pos();
            final long chunkKey = ChunkPos.pack(pos);
            if (!touchedChunks.contains(chunkKey)) {
                if (touchedChunks.size() >= options.chunkBatch()) {
                    limitReached = true;
                    break;
                }
                touchedChunks.add(chunkKey);
            }

            visited++;
            final BlockState current = level.getBlockState(pos);
            if (options.keepExisting() && !current.isAir()) {
                skipped++;
                continue;
            }
            final boolean writesBlockEntity = options.updateBlockEntities()
                    && change.hasBlockEntityData();
            if (current.equals(change.state()) && !writesBlockEntity) {
                skipped++;
                continue;
            }

            final BlockEntity oldEntity = current.hasBlockEntity()
                    ? level.getBlockEntity(pos) : null;
            final List<ItemStack> drops = options.dropItems() && !current.isAir()
                    ? Block.getDrops(current, level, pos, oldEntity, null, ItemStack.EMPTY)
                    : List.of();

            if (options.spawnParticles() && !current.isAir()) {
                current.getBlock().spawnDestroyParticles(level, pos, current);
            }

            if (!level.setBlock(pos, change.state(), options.blockUpdateFlags())) {
                failed++;
                continue;
            }
            changed++;

            if (writesBlockEntity && !loadBlockEntity(level, pos, change.blockEntityData(),
                    options.sendClientUpdates())) {
                failed++;
            }

            if (options.playSound()) {
                final SoundType sound = change.state().getSoundType();
                if (sound != SoundType.EMPTY) {
                    level.playSound(
                            null, pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5,
                            sound.getPlaceSound(), SoundSource.BLOCKS,
                            (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
                }
            }

            if (!drops.isEmpty()) {
                for (ItemStack stack : drops) {
                    Containers.dropItemStack(level, pos.getX() + 0.5, pos.getY() + 0.5,
                            pos.getZ() + 0.5, stack);
                }
            }
        }

        return new WorldEditResult(changed, visited, skipped, failed,
                System.nanoTime() - started, limitReached);
    }

    private static boolean loadBlockEntity(ServerLevel level, BlockPos pos,
                                           net.minecraft.nbt.CompoundTag data,
                                           boolean sendClientUpdates) {
        final BlockEntity entity = level.getBlockEntity(pos);
        if (entity == null) {
            return false;
        }
        try (ProblemReporter.ScopedCollector reporter =
                     new ProblemReporter.ScopedCollector(entity.problemPath(), Crythst.LOGGER)) {
            entity.loadWithComponents(TagValueInput.create(
                    reporter, level.registryAccess(), data));
            entity.setChanged();
            if (sendClientUpdates) {
                level.getChunkSource().blockChanged(pos);
            }
            return true;
        } catch (RuntimeException error) {
            Crythst.LOGGER.warn("Could not load block-entity NBT at {} in {}",
                    pos, level.dimension().identifier(), error);
            return false;
        }
    }
}
