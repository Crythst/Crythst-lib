package io.mikaple.crythst.client.region;

import io.mikaple.crythst.network.region.RegionTickState;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;

import java.util.ArrayList;
import java.util.List;

/**
 * Compact list of region sub-tick micro state.
 *
 * <p>Rows show the regions whose synced state has micro timing enabled:
 * step/sub-step counters, the due list and the last micro action. Click a row
 * to select it, then use Step buttons to ask the server to advance that
 * region's micro cursor. The screen never pauses the game, so the server keeps
 * ticking while it is open.</p>
 */
@Environment(EnvType.CLIENT)
public final class RegionMicroScreen extends Screen {
    private static final int ROW_HEIGHT = 22;
    private static final int LIST_TOP = 44;
    private static final int LIST_BOTTOM_MARGIN = 30;
    private static final int MAX_LAST_CHARS = 56;

    private String selectedName;
    private int scroll;

    public RegionMicroScreen() {
        super(Component.literal("Crythst Region Micro Timing"));
    }

    @Override
    protected void init() {
        final int bottom = this.height - 26;
        addRenderableWidget(Button.builder(Component.literal("Step +1"),
                        button -> step(1))
                .bounds(8, bottom, 68, 18).build());
        addRenderableWidget(Button.builder(Component.literal("Step +4"),
                        button -> step(4))
                .bounds(80, bottom, 68, 18).build());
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
        graphics.text(this.font, Component.literal("Crythst Region Micro Timing"),
                8, 8, 0xFFFFFF);

        final List<RegionTickState> states = microStates();
        ensureSelection(states);
        final RegionTickState selected = selected(states);
        graphics.text(this.font, Component.literal(
                        "regions=" + states.size()
                                + "  selected=" + (selected == null ? "none" : selected.name())
                                + "  F8 opens, F7 steps first"),
                8, 22, 0xA0A0A0);

        final int top = LIST_TOP;
        final int bottom = this.height - LIST_BOTTOM_MARGIN;
        if (states.isEmpty()) {
            graphics.text(this.font, Component.literal(
                            "No micro-enabled regions. Enable micro timing with /regiontick."),
                    8, top + 4, 0xE0E0A0);
        } else {
            final int visible = Math.max(1, (bottom - top) / ROW_HEIGHT);
            scroll = Math.max(0, Math.min(scroll, Math.max(0, states.size() - visible)));

            graphics.enableScissor(0, top, this.width, bottom);
            for (int i = 0; i < visible; i++) {
                final int index = scroll + i;
                if (index >= states.size()) {
                    break;
                }
                final RegionTickState state = states.get(index);
                final int y = top + i * ROW_HEIGHT;
                if (state.name().equals(selectedName)) {
                    graphics.fill(0, y - 1, this.width, y + ROW_HEIGHT - 1, 0x40FFFFFF);
                } else if ((i & 1) == 1) {
                    graphics.fill(0, y - 1, this.width, y + ROW_HEIGHT - 1, 0x18FFFFFF);
                }
                final int rowColor = state.name().equals(selectedName) ? 0xFFFFFF : 0xE0E0E0;
                graphics.text(this.font, Component.literal(
                                state.name()
                                        + "  step " + state.microStep()
                                        + "/" + state.microSubSteps()),
                        8, y, rowColor);
                final String due = state.microDue() == null || state.microDue().isEmpty()
                        ? "none" : String.join(",", state.microDue());
                final String last = state.microLast() == null || state.microLast().isBlank()
                        ? "none" : truncate(state.microLast(), MAX_LAST_CHARS);
                graphics.text(this.font, Component.literal(
                                "due " + due + "  last " + last),
                        8, y + 10, 0xA8C8D8);
            }
            graphics.disableScissor();
        }

        super.extractRenderState(graphics, mouseX, mouseY, partialTick);
    }

    @Override
    public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
        final List<RegionTickState> states = microStates();
        final int top = LIST_TOP;
        final int bottom = this.height - LIST_BOTTOM_MARGIN;
        if (event.y() >= top && event.y() < bottom && !states.isEmpty()) {
            final int visible = Math.max(1, (bottom - top) / ROW_HEIGHT);
            scroll = Math.max(0, Math.min(scroll, Math.max(0, states.size() - visible)));
            final int index = scroll + (int) ((event.y() - top) / ROW_HEIGHT);
            if (index >= 0 && index < states.size()) {
                selectedName = states.get(index).name();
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

    private void step(int count) {
        final RegionTickState state = selected(microStates());
        if (state != null) {
            RegionMicroClientNetworking.step(state.name(), count);
        }
    }

    private void ensureSelection(List<RegionTickState> states) {
        if (states.isEmpty()) {
            selectedName = null;
            return;
        }
        for (RegionTickState state : states) {
            if (state.name().equals(selectedName)) {
                return;
            }
        }
        selectedName = states.get(0).name();
    }

    private RegionTickState selected(List<RegionTickState> states) {
        if (selectedName == null) {
            return states.isEmpty() ? null : states.get(0);
        }
        for (RegionTickState state : states) {
            if (state.name().equals(selectedName)) {
                return state;
            }
        }
        return states.isEmpty() ? null : states.get(0);
    }

    private static List<RegionTickState> microStates() {
        final List<RegionTickState> states = new ArrayList<>();
        for (RegionTickState state : ClientRegionTickCache.INSTANCE.snapshot()) {
            if (state.microEnabled()) {
                states.add(state);
            }
        }
        return states;
    }

    private static String truncate(String value, int max) {
        if (value.length() <= max) {
            return value;
        }
        return value.substring(0, Math.max(0, max - 3)) + "...";
    }
}
