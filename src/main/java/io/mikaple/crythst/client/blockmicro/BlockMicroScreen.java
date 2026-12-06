package io.mikaple.crythst.client.blockmicro;

import com.mojang.blaze3d.platform.InputConstants;
import io.mikaple.crythst.integration.minecraft.world.blockmicro.BlockUpdateKind;
import io.mikaple.crythst.network.blockmicro.BlockMicroPayloads;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

/**
 * Compact timeline for recorded block updates.
 *
 * <p>Rows come from the server snapshot. Rows are grouped under a header line
 * whenever the game tick or the phase changes, and nested work is indented by
 * its recorded depth so the update tree is readable at a glance. The row at
 * the server cursor is expanded into a detail block below the list.</p>
 *
 * <p>Clicking a row jumps the server cursor; the Back/Forward buttons and the
 * arrow/Home/End keys step it. The screen never pauses the game, so the server
 * can still process the step request.</p>
 */
@Environment(EnvType.CLIENT)
public final class BlockMicroScreen extends Screen {
    private static final int ROW_HEIGHT = 11;
    private static final int HEADER_HEIGHT = 10;
    private static final int INDENT_STEP = 8;
    private static final int LIST_TOP = 34;
    private static final int LIST_BOTTOM_MARGIN = 74;
    private static final int DETAIL_TOP_MARGIN = 4;
    private static final int MAX_LABEL_CHARS = 72;
    private static final int MAX_DETAIL_CHARS = 110;

    private int scroll;
    private long lastRevision = -1L;
    private boolean lastScheduled;
    private List<Line> lines = List.of();
    private Button scheduledButton;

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
        lastScheduled = BlockMicroClientState.showScheduled();
        scheduledButton = addRenderableWidget(Button.builder(scheduledLabel(),
                        button -> {
                            BlockMicroClientState.toggleScheduled();
                            button.setMessage(scheduledLabel());
                        })
                .bounds(262, bottom, 85, 18).build());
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
                                + "  recording=" + BlockMicroClientState.recording()
                                + "  scheduled=" + (BlockMicroClientState.showScheduled()
                                ? "ON" : "OFF")),
                8, 20, 0xA0A0A0);
        if (scheduledButton != null
                && BlockMicroClientState.showScheduled() != lastScheduled) {
            lastScheduled = BlockMicroClientState.showScheduled();
            scheduledButton.setMessage(scheduledLabel());
        }

        final List<BlockMicroPayloads.Row> rows = BlockMicroClientState.rows();
        final int top = LIST_TOP;
        final int bottom = listBottom();
        if (rows.isEmpty()) {
            graphics.text(this.font, Component.literal(
                            "No recorded block updates. Use /regiontick <region> blockmicro start."),
                    8, top + 4, 0xE0E0A0);
        } else {
            final long revision = BlockMicroClientState.revision();
            if (revision != lastRevision) {
                lastRevision = revision;
                rebuildLines(rows);
                followCursor(top, bottom);
            }
            scroll = clampScroll(top, bottom);

            graphics.enableScissor(0, top, this.width, bottom);
            int y = top;
            for (int i = scroll; i < lines.size(); i++) {
                final Line line = lines.get(i);
                final int height = line.height();
                if (y + height > bottom) {
                    break;
                }
                if (line.header()) {
                    final int headerColor = 0x9FC4FF;
                    graphics.fill(0, y - 1, this.width, y + height - 2, 0x22FFFFFF);
                    graphics.text(this.font, Component.literal(line.text()), 6, y,
                            headerColor);
                } else {
                    final int index = line.rowIndex();
                    if (index >= 0 && index < rows.size()) {
                        final BlockMicroPayloads.Row row = rows.get(index);
                        if (index == cursor) {
                            graphics.fill(0, y - 1, this.width, y + height - 1, 0x40FFFFFF);
                        } else if ((i & 1) == 1) {
                            graphics.fill(0, y - 1, this.width, y + height - 1, 0x18FFFFFF);
                        }
                        final int indent = 8 + Math.max(0, row.depth()) * INDENT_STEP;
                        final String text = "#" + row.sequence() + " t" + row.tick()
                                + " [" + kindName(row.kind()) + "] " + row.label();
                        graphics.text(this.font, Component.literal(text), indent, y,
                                colorFor(row.kind()));
                    }
                }
                y += height;
            }
            graphics.disableScissor();
        }

        drawDetail(graphics, rows, cursor);
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private void drawDetail(GuiGraphicsExtractor graphics,
                            List<BlockMicroPayloads.Row> rows, int cursor) {
        final int top = listBottom() + DETAIL_TOP_MARGIN;
        graphics.fill(4, top - 2, this.width - 4, this.height - 30, 0x50000000);
        if (cursor < 0 || cursor >= rows.size()) {
            graphics.text(this.font, Component.literal("Cursor: none"),
                    8, top, 0xA0A0A0);
            return;
        }
        final BlockMicroPayloads.Row row = rows.get(cursor);
        final String phase = row.phase() == null || row.phase().isBlank()
                ? "none" : row.phase();
        graphics.text(this.font, Component.literal(
                        "Row " + row.index()
                                + "  seq #" + row.sequence()
                                + "  tick " + row.tick()
                                + "  phase " + phase
                                + "  kind " + kindName(row.kind())
                                + "  depth " + row.depth()),
                8, top, 0xFFFFFF);
        graphics.text(this.font, Component.literal(
                        "pos " + posText(row.pos())
                                + "  source " + (row.source() == null
                                ? "none" : posText(row.source()))),
                8, top + 10, 0xA8C8D8);
        graphics.text(this.font, Component.literal(
                        "label " + truncate(row.label(), MAX_LABEL_CHARS)),
                8, top + 20, 0xD8D8D8);
        final String detail = row.detail() == null || row.detail().isBlank()
                ? "none" : truncate(row.detail(), MAX_DETAIL_CHARS);
        graphics.text(this.font, Component.literal("detail " + detail),
                8, top + 30, 0xA8D8C8);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        final int top = LIST_TOP;
        final int bottom = listBottom();
        final List<BlockMicroPayloads.Row> rows = BlockMicroClientState.rows();
        if (event.y() >= top && event.y() < bottom && !rows.isEmpty()) {
            final long revision = BlockMicroClientState.revision();
            if (revision != lastRevision) {
                lastRevision = revision;
                rebuildLines(rows);
            }
            scroll = clampScroll(top, bottom);
            int y = top;
            for (int i = scroll; i < lines.size(); i++) {
                final Line line = lines.get(i);
                final int height = line.height();
                if (event.y() < y + height && !line.header()) {
                    final int index = line.rowIndex();
                    if (index >= 0 && index < rows.size()) {
                        BlockMicroClientNetworking.jump(index);
                        return true;
                    }
                }
                y += height;
                if (y >= bottom) {
                    break;
                }
            }
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY,
                                 double scrollX, double scrollY) {
        scroll -= (int) Math.signum(scrollY) * 2;
        return true;
    }

    @Override
    public boolean keyPressed(KeyEvent event) {
        switch (event.key()) {
            case InputConstants.KEY_LEFT, InputConstants.KEY_UP -> {
                BlockMicroClientNetworking.step(-1);
                return true;
            }
            case InputConstants.KEY_RIGHT, InputConstants.KEY_DOWN -> {
                BlockMicroClientNetworking.step(1);
                return true;
            }
            case InputConstants.KEY_HOME -> {
                BlockMicroClientNetworking.jump(0);
                return true;
            }
            case InputConstants.KEY_END -> {
                BlockMicroClientNetworking.jump(
                        Math.max(0, BlockMicroClientState.totalRows() - 1));
                return true;
            }
            default -> {
                return super.keyPressed(event);
            }
        }
    }

    private void rebuildLines(List<BlockMicroPayloads.Row> rows) {
        final List<Line> rebuilt = new ArrayList<>(rows.size() + 8);
        BlockMicroPayloads.Row previous = null;
        for (int i = 0; i < rows.size(); i++) {
            final BlockMicroPayloads.Row row = rows.get(i);
            if (previous == null || row.tick() != previous.tick()
                    || !Objects.equals(row.phase(), previous.phase())) {
                rebuilt.add(Line.header(headerText(row)));
            }
            rebuilt.add(Line.row(i));
            previous = row;
        }
        lines = rebuilt;
    }

    /** Scrolls so the cursor line is inside the visible window. */
    private void followCursor(int top, int bottom) {
        final int cursor = BlockMicroClientState.cursor();
        if (cursor < 0) {
            return;
        }
        final int available = bottom - top;
        int cursorLine = -1;
        for (int i = 0; i < lines.size(); i++) {
            final Line line = lines.get(i);
            if (!line.header() && line.rowIndex() == cursor) {
                cursorLine = i;
                break;
            }
        }
        if (cursorLine < 0) {
            return;
        }
        int height = 0;
        for (int i = scroll; i < cursorLine && height <= available; i++) {
            height += lines.get(i).height();
        }
        if (cursorLine < scroll || height + lines.get(cursorLine).height() > available) {
            scroll = Math.max(0, cursorLine - 2);
        }
    }

    private int clampScroll(int top, int bottom) {
        if (lines.isEmpty()) {
            return 0;
        }
        final int available = bottom - top;
        int start = Math.max(0, Math.min(scroll, lines.size() - 1));
        while (start > 0 && contentHeightFrom(start, available) < available) {
            start--;
        }
        return start;
    }

    private int contentHeightFrom(int start, int cap) {
        int height = 0;
        for (int i = start; i < lines.size() && height < cap; i++) {
            height += lines.get(i).height();
        }
        return height;
    }

    private int listBottom() {
        return this.height - LIST_BOTTOM_MARGIN;
    }

    private static Component scheduledLabel() {
        return Component.literal("Scheduled: "
                + (BlockMicroClientState.showScheduled() ? "ON" : "OFF"));
    }

    private static String headerText(BlockMicroPayloads.Row row) {
        final String phase = row.phase() == null || row.phase().isBlank()
                ? "phase none" : "phase " + row.phase();
        return "\u2500\u2500 t" + row.tick() + "  \u00B7  " + phase + " \u2500\u2500";
    }

    private static String posText(net.minecraft.core.BlockPos pos) {
        return "(" + pos.getX() + "," + pos.getY() + "," + pos.getZ() + ")";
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

    private static String truncate(String value, int max) {
        if (value == null) {
            return "none";
        }
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, Math.max(0, max - 3)) + "...";
    }

    /** One rendered line: either a phase/tick header or a timeline row. */
    private record Line(boolean header, int rowIndex, String text) {
        static Line header(String text) {
            return new Line(true, -1, text);
        }

        static Line row(int rowIndex) {
            return new Line(false, rowIndex, "");
        }

        int height() {
            return header ? HEADER_HEIGHT : ROW_HEIGHT;
        }
    }
}
