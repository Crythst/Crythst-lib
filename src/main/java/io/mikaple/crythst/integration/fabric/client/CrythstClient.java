package io.mikaple.crythst.integration.fabric.client;

import io.mikaple.crythst.Crythst;
import io.mikaple.crythst.client.render.RenderApiClient;
import io.mikaple.crythst.client.render.block.SpecialBlockRenderManager;
import io.mikaple.crythst.client.render.item.CrythstItemSpecialRenderers;
import net.fabricmc.api.ClientModInitializer;

/** Client entrypoint for Crythst core renderers. */
public final class CrythstClient implements ClientModInitializer {
    @Override
    public void onInitializeClient() {
        CrythstItemSpecialRenderers.register();
        SpecialBlockRenderManager.register();
        RenderApiClient.register();
        Crythst.LOGGER.info("Crythst core client renderers registered");
    }
}
