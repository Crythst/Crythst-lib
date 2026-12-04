package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignTextSlot;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a player's sign text update is applied.
 * Cancellation drops the update on the server. Clients may temporarily show
 * their local text until vanilla resynchronises the block.
 */
public final class PlayerSignEditEvent extends AbstractPlayerEvent {
    private final BlockPos pos;
    private final SignTextSlot slot;
    private final List<String> lines;
    private final @Nullable SignBlockEntity sign;

    public PlayerSignEditEvent(ServerPlayer player, BlockPos pos, SignTextSlot slot, List<String> lines, SignBlockEntity sign) {
        super(player, true);
        this.pos = Validate.notNull(pos, "pos");
        this.slot = Validate.notNull(slot, "slot");
        this.lines = List.copyOf(Validate.notNull(lines, "lines"));
        this.sign = sign;
    }

    public BlockPos pos() {
        return pos;
    }

    public SignTextSlot slot() {
        return slot;
    }

    public List<String> lines() {
        return lines;
    }

    public @Nullable SignBlockEntity sign() {
        return sign;
    }
}
