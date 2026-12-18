package io.mikaple.crythst.integration.minecraft;

import com.mojang.brigadier.context.CommandContext;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.mojang.brigadier.suggestion.Suggestions;
import com.mojang.brigadier.suggestion.SuggestionsBuilder;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.suggestions.ServerOnlyCustomSuggestion;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;

import java.util.concurrent.CompletableFuture;

/**
 * Bridges Crythst's server-side dynamic tab completions to the 26.4
 * serializable command-suggestion protocol.
 *
 * <p>Vanilla clients receive the command tree as a serializable descriptor;
 * custom suggestion providers must therefore implement
 * {@link net.minecraft.commands.suggestions.CustomSuggestion}. Server-only
 * suggestions serialize as {@code minecraft:ask_server}, so the vanilla client
 * asks the server for the list and the server runs the generator against the
 * live world/server state. This keeps all Crythst suggestions usable from an
 * unmodified client without registering a custom suggestion type.</p>
 */
public final class CommandSuggestions {
    @FunctionalInterface
    public interface ServerGenerator {
        CompletableFuture<Suggestions> generate(MinecraftServer server,
                                                 SuggestionContext source,
                                                 SuggestionsBuilder builder)
                throws CommandSyntaxException;
    }

    private CommandSuggestions() {
    }

    /** Creates a vanilla-serializable server-side suggestion provider. */
    public static SuggestionProvider<CommandSourceStack> serverOnly(ServerGenerator generator) {
        return SuggestionProviders.serverOnly(new ServerOnlyCustomSuggestion() {
            @Override
            public CompletableFuture<Suggestions> generate(MinecraftServer server,
                                                           CommandContext<? extends SuggestionContext> context,
                                                           SuggestionsBuilder builder)
                    throws CommandSyntaxException {
                return generator.generate(server, context.getSource(), builder);
            }
        });
    }
}
