package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.context.ParsedCommandNode;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import net.minecraft.commands.arguments.ScoreHolderArgument;

/**
 * Token access for permission nodes in {@code /perm} commands.
 *
 * <p>Commands deliberately use the vanilla {@link ScoreHolderArgument} instead
 * of a custom {@code ArgumentType}. A custom argument type needs an entry in
 * the command-argument registry, and that entry is not understood by vanilla
 * clients. {@code ScoreHolderArgument} reads one whitespace-delimited token,
 * so it accepts wildcard nodes such as {@code *}, {@code crythst.*} and
 * {@code crythst.world.*} while keeping the command tree fully vanilla.</p>
 *
 * <p>The parsed score-holder value is not used. The raw token is recovered from
 * Brigadier's parse range so wildcard characters reach the permission model
 * unchanged.</p>
 */
public final class PermissionNodeArgument {
    private PermissionNodeArgument() {
    }

    /** The vanilla argument type used for permission-node tokens. */
    public static ArgumentType<ScoreHolderArgument.Result> argument() {
        return ScoreHolderArgument.scoreHolder();
    }

    /** Reads the raw, unmodified permission-node token from the parse context. */
    public static String getNode(CommandContext<?> context, String name) {
        for (ParsedCommandNode<?> parsed : context.getNodes()) {
            if (parsed.getNode() instanceof ArgumentCommandNode<?, ?> argument
                    && argument.getName().equals(name)) {
                return parsed.getRange().get(context.getInput());
            }
        }
        throw new IllegalStateException("Missing permission node argument: " + name);
    }
}
