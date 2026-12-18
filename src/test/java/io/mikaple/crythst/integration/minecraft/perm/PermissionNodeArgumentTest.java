package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.arguments.ScoreHolderArgument;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PermissionNodeArgumentTest {
    private static final Object SOURCE = new Object();

    @Test
    void parsesWildcardTokensThatWordArgumentsReject() throws Exception {
        assertToken("*");
        assertToken("crythst.*");
        assertToken("crythst.world.*");
    }

    @Test
    void stopsAtTheTrailingTrueLiteral() throws Exception {
        final StringReader reader = new StringReader("crythst.world.* true");
        PermissionNodeArgument.argument().parse(reader, SOURCE);
        assertEquals(" true", reader.getRemaining());
    }

    private static void assertToken(String token) throws Exception {
        final AtomicReference<String> captured = new AtomicReference<>();
        final CommandDispatcher<Object> dispatcher = new CommandDispatcher<>();
        dispatcher.register(LiteralArgumentBuilder.<Object>literal("perm")
                .then(RequiredArgumentBuilder
                        .<Object, ScoreHolderArgument.Result>argument(
                                "node", PermissionNodeArgument.argument())
                        .then(LiteralArgumentBuilder.<Object>literal("true")
                                .executes(context -> {
                                    captured.set(PermissionNodeArgument.getNode(context, "node"));
                                    return 1;
                                }))));

        final ParseResults<Object> parsed = dispatcher.parse("perm " + token + " true", SOURCE);
        dispatcher.execute(parsed);
        assertEquals(token, captured.get());
    }
}
