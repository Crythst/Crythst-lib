package io.mikaple.crythst.client.subtick;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/**
 * Client keybindings for the live subtick screen and stepping.
 */
@Environment(EnvType.CLIENT)
public final class SubtickKeys {
    public static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.crythst.subtick.open",
                    InputConstants.Type.KEYBOARD, InputConstants.KEY_F10,
                    KeyMapping.Category.DEBUG));
    public static final KeyMapping FORWARD = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.crythst.subtick.forward",
                    InputConstants.Type.KEYBOARD, InputConstants.KEY_RBRACKET,
                    KeyMapping.Category.DEBUG));

    private SubtickKeys() {
    }

    /** Forces early class initialization so key mappings register before Options exists. */
    public static void register() {
        // Intentionally empty; the static fields above do the work.
    }
}
