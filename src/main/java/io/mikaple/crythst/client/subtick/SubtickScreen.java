package io.mikaple.crythst.client.subtick;

import com.mojang.blaze3d.platform.InputConstants;
import io.mikaple.crythst.integration.minecraft.world.subtick.SubtickKind;
import io.mikaple.crythst.network.subtick.SubtickPayloads;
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
 * Live view of the current subtick update.
 *
 * <p>Unlike the old recorder screen there is no history cursor, jump list or
 * rewind. Rows mirror the latest live update snapshot from the server manager;
 * Update buttons request one immediate update through the manager, not a whole
 * tick.</p>
 */
@Environment(EnvType.CLIENT)
public final class SubtickScreen extends Screen {
    private static final int ROW_HEIGHT = 11;
    private static final int HEADER_HEIGHT = 10;
    private static final int INDENT_STEP = 8;
    private static final int LIST_TOP = 34;
    private static final int LIST_BOTTOM_MARGIN = 30;
    private static final int MAX_LABEL_CHARS = 84;

    private int scroll;
    private long lastRevision = -1L;
    private boolean lastScheduled;
    private List<Line> lines = List.of();
    private Button scheduledButton;

    public SubtickScreen() {
        super(Component.literal("Crythst Subtick Live"));
    }

    @Override
    protected void init() {
        SubtickClientNetworking.request();
        final int bottom = this.height - 26;
        addRenderableWidget(Button.builder(Component.literal("Update +1"),
                        button -> step(1))
                .bounds(8, bottom, 78, 18).build());
        lastScheduled = SubtickClientState.showScheduled();
        scheduledButton = addRenderableWidget(Button.builder(scheduledLabel(),
                        button -> {
                            SubtickClientState.toggleScheduled();
                            button.setMessage(scheduledLabel());
                        })
                .bounds(92, bottom, 110, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Close"),
                        button -> onClose())
                .bounds(this.width - 78, bottom, 70, 18).build());
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float partialTick) {
        graphics.fill(0, 0, this.width, this.height, 0xD0101010);
        graphics.text(this.font, Component.literal("Crythst Subtick Live"),
                8, 8, 0xFFFFFF);

        final String region = SubtickClientState.region();
        graphics.text(this.font, Component.literal(
                        "region=" + (region.isEmpty() ? "none" : region)
                                + "  active=" + SubtickClientState.active()
                                + "  update=" + SubtickClientState.update()
                                + "  tick=" + SubtickClientState.tick()
                                + "  auto=" + (SubtickClientState.autoStep() ? "ON" : "OFF")
                                + " delay=" + (SubtickClientState.autoDelayMillis() / 1000.0)
                                + "s"
                                + " stopOnChange=" + (SubtickClientState.autoStopOnBlockChange()
                                ? "ON" : "OFF")
                                + " nextTick=" + (SubtickClientState.autoNextTick()
                                ? "ON" : "OFF")
                                + "  events=" + SubtickClientState.events().size()
                                + "/" + SubtickClientState.totalEvents()
                                + "  scheduled=" + (SubtickClientState.showScheduled()
                                ? "ON" : "OFF")),
                8, 20, 0xA0A0A0);
        if (scheduledButton != null
                && SubtickClientState.showScheduled() != lastScheduled) {
            lastScheduled = SubtickClientState.showScheduled();
            scheduledButton.setMessage(scheduledLabel());
        }

        final List<SubtickPayloads.Event> events = SubtickClientState.events();
        final int top = LIST_TOP;
        final int bottom = listBottom();
        if (events.isEmpty()) {
            graphics.text(this.font, Component.literal(
                            "No live subtick events. Use /regiontick <region> subtick start, then Update +1."),
                    8, top + 4, 0xE0E0A0);
        } else {
            final long revision = SubtickClientState.revision();
            if (revision != lastRevision) {
                lastRevision = revision;
                rebuildLines(events);
                scroll = Math.min(scroll, Math.max(0, lines.size() - 1));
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
                    graphics.fill(0, y - 1, this.width, y + height - 2, 0x22FFFFFF);
                    graphics.text(this.font, Component.literal(line.text()), 6, y, 0x9FC4FF);
                } else {
                    final int index = line.rowIndex();
                    if (index >= 0 && index < events.size()) {
                        final SubtickPayloads.Event event = events.get(index);
                        if ((i & 1) == 1) {
                            graphics.fill(0, y - 1, this.width, y + height - 1, 0x18FFFFFF);
                        }
                        final int indent = 8 + Math.max(0, event.depth()) * INDENT_STEP;
                        final String text = "#" + event.sequence() + " t" + event.tick()
                                + " [" + kindName(event.kind()) + "] "
                                + "[" + phase(event) + "] "
                                + truncate(event.label(), MAX_LABEL_CHARS)
                                + (event.detail() == null || event.detail().isBlank()
                                ? "" : " | " + truncate(event.detail(), MAX_LABEL_CHARS));
                        graphics.text(this.font, Component.literal(text), indent, y,
                                colorFor(event.kind()));
                    }
                }
                y += height;
            }
            graphics.disableScissor();
        }
        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    private void step(int count) {
        final String region = SubtickClientState.region();
        if (region != null && !region.isBlank()) {
            SubtickClientNetworking.step(region, count);
        } else {
            SubtickClientNetworking.request();
        }
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        final int top = LIST_TOP;
        final int bottom = listBottom();
        final List<SubtickPayloads.Event> events = SubtickClientState.events();
        if (event.y() >= top && event.y() < bottom && !events.isEmpty()) {
            final long revision = SubtickClientState.revision();
            if (revision != lastRevision) {
                lastRevision = revision;
                rebuildLines(events);
            }
            scroll = clampScroll(top, bottom);
            int y = top;
            for (int i = scroll; i < lines.size(); i++) {
                final Line line = lines.get(i);
                final int height = line.height();
                if (event.y() < y + height && !line.header()) {
                    return true;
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
            case InputConstants.KEY_RIGHT, InputConstants.KEY_DOWN, InputConstants.KEY_RETURN -> {
                step(1);
                return true;
            }
            default -> {
                return super.keyPressed(event);
            }
        }
    }

    private void rebuildLines(List<SubtickPayloads.Event> events) {
        final List<Line> rebuilt = new ArrayList<>(events.size() + 8);
        SubtickPayloads.Event previous = null;
        for (int i = 0; i < events.size(); i++) {
            final SubtickPayloads.Event event = events.get(i);
            if (previous == null || !Objects.equals(event.phase(), previous.phase())) {
                rebuilt.add(Line.header(headerText(event)));
            }
            rebuilt.add(Line.row(i));
            previous = event;
        }
        lines = rebuilt;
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
                + (SubtickClientState.showScheduled() ? "ON" : "OFF"));
    }

    private static String headerText(SubtickPayloads.Event event) {
        return "\u2500\u2500 update #" + SubtickClientState.update()
                + "  t" + event.tick()
                + "  \u00B7  phase " + phase(event) + " \u2500\u2500";
    }

    private static String phase(SubtickPayloads.Event event) {
        return event.phase() == null || event.phase().isBlank() ? "none" : event.phase();
    }

    private static String kindName(int ordinal) {
        final SubtickKind[] values = SubtickKind.values();
        return ordinal >= 0 && ordinal < values.length ? values[ordinal].id() : "?";
    }

    private static int colorFor(int ordinal) {
        return switch (ordinal) {
            case 0 -> 0xFF8A8A;
            case 1 -> 0x8AF7FF;
            case 2 -> 0xFFD27A;
            case 3 -> 0x8CFF8C;
            case 4 -> 0xFFFF66;
            case 5 -> 0xFFB86C;
            case 6 -> 0xFFFFFF;
            case 7 -> 0xFF6C9A;
            case 8 -> 0xB58CFF;
            case 9 -> 0x6CA8FF;
            default -> 0x9AE6B4;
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
