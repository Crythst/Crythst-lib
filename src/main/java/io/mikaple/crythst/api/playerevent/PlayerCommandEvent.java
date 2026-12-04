package io.mikaple.crythst.api.playerevent;

import io.mikaple.crythst.util.Validate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.level.ServerPlayer;

/**
 * Fired before a command from a player source is executed.
 * Cancellation prevents command execution entirely.
 */
public final class PlayerCommandEvent extends AbstractPlayerEvent {
    private final String command;
    private final CommandSourceStack source;

    public PlayerCommandEvent(ServerPlayer player, String command, CommandSourceStack source) {
        super(player, true);
        this.command = Validate.notNull(command, "command");
        this.source = Validate.notNull(source, "source");
    }

    public String command() {
        return command;
    }

    public CommandSourceStack source() {
        return source;
    }
}
