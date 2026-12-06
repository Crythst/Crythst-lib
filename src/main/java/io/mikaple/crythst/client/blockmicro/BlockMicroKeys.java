package io.mikaple.crythst.client.blockmicro;

import com.mojang.blaze3d.platform.InputConstants;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;

/**
 * Client keybindings for the block-micro timeline.
 *
 * <p>F10 opens the timeline, left/right bracket step the server cursor. All
 * three are in the debug category so they do not look like gameplay binds.</p>
 */
@Environment(EnvType.CLIENT)
public final class BlockMicroKeys {
    public static final KeyMapping OPEN = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.crythst.blockmicro.open",
                    InputConstants.Type.KEYBOARD, InputConstants.KEY_F10,
                    KeyMapping.Category.DEBUG));
    public static final KeyMapping BACK = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.crythst.blockmicro.back",
                    InputConstants.Type.KEYBOARD, InputConstants.KEY_LBRACKET,
                    KeyMapping.Category.DEBUG));
    public static final KeyMapping FORWARD = KeyMappingHelper.registerKeyMapping(
            new KeyMapping("key.crythst.blockmicro.forward",
                    InputConstants.Type.KEYBOARD, InputConstants.KEY_RBRACKET,
                    KeyMapping.Category.DEBUG));

    private BlockMicroKeys() {
    }

    /** Forces early class initialization so key mappings register before Options exists. */
    public static void register() {
        // Intentionally empty; the static fields above do the work.
    }
}
