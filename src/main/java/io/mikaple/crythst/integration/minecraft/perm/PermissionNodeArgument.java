package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.exceptions.SimpleCommandExceptionType;
import net.minecraft.commands.synchronization.SingletonArgumentInfo;
import net.minecraft.network.chat.Component;

import java.util.Collection;
import java.util.List;

/**
 * Permission-node argument that accepts wildcard nodes such as {@code *},
 * {@code crythst.*} and {@code crythst.world.*}.
 *
 * <p>Brigadier's {@link com.mojang.brigadier.arguments.StringArgumentType#word()}
 * only accepts its unquoted word character set, which excludes {@code *}.
 * Using {@link StringReader#readString()} keeps the argument whitespace-delimited
 * while allowing the full permission-node alphabet.</p>
 */
public final class PermissionNodeArgument implements ArgumentType<String> {
    private static final PermissionNodeArgument INSTANCE = new PermissionNodeArgument();
    private static final Collection<String> EXAMPLES = List.of(
            "*", "crythst.*", "crythst.world.fill");
    private static final SimpleCommandExceptionType ERROR_EMPTY =
            new SimpleCommandExceptionType(Component.literal("Permission node must not be empty"));

    private PermissionNodeArgument() {
    }

    public static PermissionNodeArgument node() {
        return INSTANCE;
    }

    /**
     * The command-argument serializer metadata. The argument type must be
     * registered with {@code ArgumentTypeRegistry} using this serializer before
     * any command tree containing it is sent to a client; otherwise the command
     * serializer reports {@code Unrecognized argument type ...}.
     */
    public static SingletonArgumentInfo<PermissionNodeArgument> serializer() {
        return SingletonArgumentInfo.contextFree(PermissionNodeArgument::node);
    }

    public static String getNode(CommandContext<?> context, String name) {
        return context.getArgument(name, String.class);
    }

    @Override
    public String parse(StringReader reader) throws CommandSyntaxException {
        final int start = reader.getCursor();
        while (reader.canRead() && !Character.isWhitespace(reader.peek())) {
            reader.skip();
        }
        if (reader.getCursor() == start) {
            throw ERROR_EMPTY.createWithContext(reader);
        }
        return reader.getString().substring(start, reader.getCursor());
    }

    @Override
    public Collection<String> getExamples() {
        return EXAMPLES;
    }
}
