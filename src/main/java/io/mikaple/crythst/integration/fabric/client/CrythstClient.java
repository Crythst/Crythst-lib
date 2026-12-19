package io.mikaple.crythst.integration.fabric.client;

import com.mojang.blaze3d.platform.InputConstants;
import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.client.render.RenderApiClient;
import io.mikaple.crythst.client.render.block.SpecialBlockRenderManager;
import io.mikaple.crythst.client.render.item.CrythstItemSpecialRenderers;
import io.mikaple.crythst.client.subtick.SubtickClientNetworking;
import io.mikaple.crythst.client.subtick.SubtickClientState;
import io.mikaple.crythst.client.subtick.SubtickKeys;
import io.mikaple.crythst.client.subtick.SubtickScreen;
import io.mikaple.crythst.integration.fabric.network.RegionTickSync;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;

/** Client entrypoint for Crythst core renderers/subtick/region tools. */
public final class CrythstClient implements ClientModInitializer {
    private static final KeyMapping TOGGLE_SUBTICK_SCHEDULED = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.crythst.subtick.scheduled",
                    InputConstants.Type.KEYBOARD, InputConstants.KEY_G,
                    KeyMapping.Category.DEBUG));

    @Override
    public void onInitializeClient() {
        SubtickKeys.register();
        CrythstItemSpecialRenderers.register();
        SpecialBlockRenderManager.register();
        RegionTickSync.registerClient();
        SubtickClientNetworking.register();
        RenderApiClient.register();
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            SubtickClientState.validateFrozenState();
            while (SubtickKeys.OPEN.consumeClick()) {
                if (client.player != null) {
                    client.setScreenAndShow(new SubtickScreen());
                }
            }
            while (SubtickKeys.FORWARD.consumeClick()) {
                SubtickClientNetworking.step(SubtickClientState.region(), 1);
            }
            while (TOGGLE_SUBTICK_SCHEDULED.consumeClick()) {
                final boolean enabled = SubtickClientState.toggleScheduled();
                if (client.player != null) {
                    client.player.sendOverlayMessage(Component.literal(
                            "Crythst scheduled ticks " + (enabled ? "enabled" : "disabled")));
                }
            }
        });
        Crythst.LOGGER.info("Crythst core client renderers registered");
    }
}
