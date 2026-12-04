package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerInput;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

/**
 * Fired before a container-menu click is processed.
 * Cancellation drops the click; vanilla resynchronises the menu with the
 * client.
 */
public final class PlayerInventoryClickEvent extends AbstractPlayerEvent {
    private final AbstractContainerMenu menu;
    private final int slotId;
    private final int button;
    private final ContainerInput input;
    private final @Nullable Slot slot;
    private final ItemStack carried;

    public PlayerInventoryClickEvent(ServerPlayer player, AbstractContainerMenu menu, int slotId, int button, ContainerInput input, Slot slot, ItemStack carried) {
        super(player, true);
        this.menu = Validate.notNull(menu, "menu");
        this.slotId = slotId;
        this.button = button;
        this.input = Validate.notNull(input, "input");
        this.slot = slot;
        this.carried = Validate.notNull(carried, "carried").copy();
    }

    public AbstractContainerMenu menu() {
        return menu;
    }

    public int slotId() {
        return slotId;
    }

    public int button() {
        return button;
    }

    public ContainerInput input() {
        return input;
    }

    public @Nullable Slot slot() {
        return slot;
    }

    public ItemStack carried() {
        return carried;
    }
}
