package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.ParseResults;
import com.mojang.brigadier.StringReader;
import com.mojang.brigadier.builder.LiteralArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import net.minecraft.commands.ParseContext;
import net.minecraft.commands.arguments.ScoreHolderArgument;
import net.minecraft.commands.arguments.ValidationWrapper;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderGetter;
import net.minecraft.server.permissions.PermissionSet;
import net.minecraft.util.context.ContextKeySet;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.world.level.storage.loot.Validatable;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PermissionNodeArgumentTest {
    /**
     * 26.4 command arguments parse against an explicit {@link ParseContext};
     * this minimal context allows selectors and needs no backing server.
     */
    private static final ParseContext SOURCE = new ParseContext() {
        @Override
        public boolean allowsSelectors() {
            return true;
        }

        @Override
        public PermissionSet permissions() {
            return PermissionSet.ALL_PERMISSIONS;
        }

        @Override
        public HolderGetter.Provider holderGetters() {
            return null;
        }

        @Override
        public FeatureFlagSet enabledFeatures() {
            return FeatureFlagSet.of();
        }

        @Override
        public <T extends Validatable> ValidationWrapper<T> getOrCreateValidationWrapper(
                Holder<T> holder, ContextKeySet contextKeySet) {
            throw new UnsupportedOperationException();
        }
    };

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
        final CommandDispatcher<ParseContext> dispatcher = new CommandDispatcher<>();
        dispatcher.register(LiteralArgumentBuilder.<ParseContext>literal("perm")
                .then(RequiredArgumentBuilder
                        .<ParseContext, ScoreHolderArgument.Result>argument(
                                "node", PermissionNodeArgument.argument())
                        .then(LiteralArgumentBuilder.<ParseContext>literal("true")
                                .executes(context -> {
                                    captured.set(PermissionNodeArgument.getNode(context, "node"));
                                    return 1;
                                }))));

        final ParseResults<ParseContext> parsed = dispatcher.parse("perm " + token + " true", SOURCE);
        dispatcher.execute(parsed);
        assertEquals(token, captured.get());
    }
}
