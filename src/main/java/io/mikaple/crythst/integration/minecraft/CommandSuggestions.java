package io.mikaple.crythst.integration.minecraft;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.server.MinecraftServer;

import java.util.concurrent.CompletableFuture;

/**
 * Bridges Crythst's server-side dynamic tab completions.
 *
 * <p>Custom suggestion providers that are not registered in
 * {@code SuggestionProviders} serialize as {@code minecraft:ask_server}, so the
 * client asks the server for completions and the server runs the generator
 * against the live world/server state. This keeps all Crythst suggestions
 * usable from an unmodified client.</p>
 */
public final class CommandSuggestions {
    @FunctionalInterface
    public interface ServerGenerator {
        CompletableFuture<Suggestions> generate(MinecraftServer server,
                                                 CommandSourceStack source,
                                                 SuggestionsBuilder builder)
                throws CommandSyntaxException;
    }

    private CommandSuggestions() {
    }

    /** Creates a vanilla-serializable server-side suggestion provider. */
    public static SuggestionProvider<CommandSourceStack> serverOnly(ServerGenerator generator) {
        return (context, builder) ->
                generator.generate(context.getSource().getServer(), context.getSource(), builder);
    }
}
