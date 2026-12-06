package io.mikaple.crythst.client.blockmicro;

import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateKind;
import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Compact timeline for recorded block updates.
 *
 * <p>Rows come from the server snapshot. Clicking a row jumps the server
 * cursor; the Back/Forward buttons step it. The screen never pauses the game,
 * so the server can still process the step request.</p>
 */
@Environment(EnvType.CLIENT)
public final class BlockMicroScreen extends Screen {
    private static final int ROW_HEIGHT = 11;
    private static final int LIST_TOP = 34;
    private static final int LIST_BOTTOM_MARGIN = 28;

    private int scroll;
    private long lastRevision = -1L;

    public BlockMicroScreen() {
        super(Component.literal("Crythst Block Micro Timeline"));
    }

    @Override
    protected void init() {
        BlockMicroClientNetworking.request();
        final int bottom = this.height - 26;
        addRenderableWidget(Button.builder(Component.literal("\u25C0 Back"),
                        button -> BlockMicroClientNetworking.step(-1))
                .bounds(8, bottom, 70, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Forward \u25B6"),
                        button -> BlockMicroClientNetworking.step(1))
                .bounds(82, bottom, 76, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Start"),
                        button -> BlockMicroClientNetworking.jump(0))
                .bounds(162, bottom, 50, 18).build());
        addRenderableWidget(Button.builder(Component.literal("End"),
                        button -> BlockMicroClientNetworking.jump(
                                Math.max(0, BlockMicroClientState.totalRows() - 1)))
                .bounds(216, bottom, 44, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Close"),
                        button -> onClose())
                .bounds(this.width - 78, bottom, 70, 18).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY,
                                   float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xD0101010);
        graphics.text(this.font, Component.literal("Crythst Block Micro Timeline"),
                8, 8, 0xFFFFFF);

        final String region = BlockMicroClientState.region();
        final int cursor = BlockMicroClientState.cursor();
        final int total = BlockMicroClientState.totalRows();
        graphics.text(this.font, Component.literal(
                        "region=" + (region.isEmpty() ? "none" : region)
                                + "  rows=" + total
                                + "  cursor=" + (cursor + 1)
                                + "  recording=" + BlockMicroClientState.recording()),
                8, 20, 0xA0A0A0);

        final List<BlockMicroPayloads.Row> rows = BlockMicroClientState.rows();
        final int top = LIST_TOP;
        final int bottom = this.height - LIST_BOTTOM_MARGIN;
        if (rows.isEmpty()) {
            graphics.text(this.font, Component.literal(
                            "No recorded block updates. Use /regiontick <region> blockmicro start."),
                    8, top + 4, 0xE0E0A0);
        } else {
            final int visible = Math.max(1, (bottom - top) / ROW_HEIGHT);
            final long revision = BlockMicroClientState.revision();
            if (revision != lastRevision) {
                lastRevision = revision;
                if (cursor >= 0) {
                    if (cursor < scroll) {
                        scroll = Math.max(0, cursor - 2);
                    } else if (cursor >= scroll + visible) {
                        scroll = cursor - visible + 3;
                    }
                }
            }
            scroll = Math.max(0, Math.min(scroll, Math.max(0, rows.size() - visible)));

            graphics.enableScissor(0, top, this.width, bottom);
            for (int i = 0; i < visible; i++) {
                final int index = scroll + i;
                if (index >= rows.size()) {
                    break;
                }
                final BlockMicroPayloads.Row row = rows.get(index);
                final int y = top + i * ROW_HEIGHT;
                if (index == cursor) {
                    graphics.fill(0, y - 1, this.width, y + ROW_HEIGHT - 1, 0x40FFFFFF);
                } else if ((i & 1) == 1) {
                    graphics.fill(0, y - 1, this.width, y + ROW_HEIGHT - 1, 0x18FFFFFF);
                }
                final String text = "#" + row.index() + " t" + row.tick()
                        + " [" + kindName(row.kind()) + "] " + row.label();
                graphics.text(this.font, Component.literal(text), 8, y,
                        colorFor(row.kind()));
            }
            graphics.disableScissor();
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        final int top = LIST_TOP;
        final int bottom = this.height - LIST_BOTTOM_MARGIN;
        final List<BlockMicroPayloads.Row> rows = BlockMicroClientState.rows();
        if (event.y() >= top && event.y() < bottom && !rows.isEmpty()) {
            final int index = scroll + (int) ((event.y() - top) / ROW_HEIGHT);
            if (index >= 0 && index < rows.size()) {
                BlockMicroClientNetworking.jump(index);
                return true;
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        scroll -= (int) Math.signum(scrollY) * 3;
        return true;
    }

    private static String kindName(int ordinal) {
        final BlockUpdateKind[] values = BlockUpdateKind.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal].id() : "?";
    }

    private static int colorFor(int ordinal) {
        return switch (ordinal) {
            case 0 -> 0xFF8A8A;
            case 1 -> 0x8AF7FF;
            case 2 -> 0xFFD27A;
            case 3 -> 0x8CFF8C;
            default -> 0xFFFFFF;
        };
    }
}
