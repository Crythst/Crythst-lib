package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.network.chat.PlayerChatMessage;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired before a player chat message is broadcast.
 * Cancellation prevents the chat message from being sent.
 */
public final class PlayerChatEvent extends AbstractPlayerEvent {
    private final PlayerChatMessage message;
    private final String text;

    public PlayerChatEvent(ServerPlayer player, PlayerChatMessage message, String text) {
        super(player, true);
        this.message = Validate.notNull(message, "message");
        this.text = Validate.notNull(text, "text");
    }

    public PlayerChatMessage message() {
        return message;
    }

    public String text() {
        return text;
    }
}
