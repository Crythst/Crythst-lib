package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.builder.RequiredArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ScoreHolderArgument;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.commands.synchronization.SuggestionProviders;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlagSet;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for command-tree serialization.
 *
 * <p>Vanilla clients only know the argument and suggestion types registered by
 * {@link BuiltInRegistries#COMMAND_ARGUMENT_TYPE} and
 * {@link BuiltInRegistries#COMMAND_SUGGESTION_TYPE}. A custom wildcard argument
 * therefore makes the {@code /perm} tree impossible for a vanilla client to
 * deserialize. This test walks the real tree, checks every argument unwraps to
 * a serializable vanilla declaration, and round-trips the tree through the
 * real command packet codec.</p>
 */
class PermissionNodeArgumentRegistrationTest {
    @BeforeAll
    static void bootstrap() {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void everyPermArgumentTypeIsVanillaSerializable() {
        final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        PermCommand.registerCommands(dispatcher, null, null);

        final Set<ArgumentType<?>> types = new LinkedHashSet<>();
        final Deque<CommandNode<CommandSourceStack>> pending = new ArrayDeque<>();
        pending.add(dispatcher.getRoot());
        while (!pending.isEmpty()) {
            final CommandNode<CommandSourceStack> node = pending.removeFirst();
            if (node instanceof ArgumentCommandNode<?, ?> argument) {
                types.add(argument.getType());
            }
            pending.addAll(node.getChildren());
        }

        boolean sawScoreHolder = false;
        for (ArgumentType<?> type : types) {
            assertTrue(isVanilla(type.getClass()),
                    () -> "custom command argument type would break vanilla clients: "
                            + type.getClass().getName());
            assertTrue(ArgumentTypeInfos.isClassRecognized(type.getClass()),
                    () -> "unserializable command argument type: " + type.getClass().getName());
            assertDoesNotThrow(() -> ArgumentTypeInfos.byClass(type));
            if (type instanceof ScoreHolderArgument) {
                sawScoreHolder = true;
            }
        }
        assertTrue(sawScoreHolder,
                "the /perm tree should use the vanilla score-holder token argument");
    }

    @Test
    void commandArgumentAndSuggestionRegistriesHaveNoCrythstEntries() {
        assertTrue(BuiltInRegistries.COMMAND_ARGUMENT_TYPE.keySet().stream()
                        .noneMatch(id -> id.getNamespace().equals("crythst")),
                "vanilla clients cannot deserialize custom command argument types");
    }

    @Test
    void permTreeSurvivesTheVanillaCommandPacketCodec() {
        final CommandDispatcher<CommandSourceStack> dispatcher = new CommandDispatcher<>();
        PermCommand.registerCommands(dispatcher, null, null);

        final ClientboundCommandsPacket packet = new ClientboundCommandsPacket(
                dispatcher.getRoot(), new TestNodeInspector());
        final FriendlyByteBuf buffer = new FriendlyByteBuf(Unpooled.buffer());
        ClientboundCommandsPacket.STREAM_CODEC.encode(buffer, packet);
        final ClientboundCommandsPacket decoded =
                ClientboundCommandsPacket.STREAM_CODEC.decode(buffer);

        final CommandBuildContext buildContext = CommandBuildContext.simple(
                new HolderLookup.Provider() {
                    @Override
                    public java.util.stream.Stream<
                            net.minecraft.resources.ResourceKey<? extends net.minecraft.core.Registry<?>>>
                            listRegistryKeys() {
                        return java.util.stream.Stream.empty();
                    }

                    @Override
                    public <T> java.util.Optional<?
                            extends HolderLookup.RegistryLookup<T>> lookup(
                            net.minecraft.resources.ResourceKey<? extends
                                    net.minecraft.core.Registry<? extends T>> key) {
                        return java.util.Optional.empty();
                    }
                }, FeatureFlagSet.of());
        final RootCommandNode<CommandSourceStack> root =
                decoded.getRoot(buildContext, new TestNodeBuilder());

        assertNotNull(root.getChild("perm"), "vanilla command-tree round trip lost /perm");
    }

    private static final class TestNodeInspector
            implements ClientboundCommandsPacket.NodeInspector<CommandSourceStack> {
        @Override
        public net.minecraft.resources.Identifier suggestionId(
                ArgumentCommandNode<CommandSourceStack, ?> node) {
            final var provider = node.getCustomSuggestions();
            return provider == null ? null : SuggestionProviders.getName(provider);
        }

        @Override
        public boolean isExecutable(CommandNode<CommandSourceStack> node) {
            return node.getCommand() != null;
        }

        @Override
        public boolean isRestricted(CommandNode<CommandSourceStack> node) {
            return false;
        }
    }

    private static final class TestNodeBuilder
            implements ClientboundCommandsPacket.NodeBuilder<CommandSourceStack> {
        @Override
        public ArgumentBuilder<CommandSourceStack, ?> createLiteral(String name) {
            return Commands.literal(name);
        }

        @Override
        @SuppressWarnings({"unchecked", "rawtypes"})
        public ArgumentBuilder<CommandSourceStack, ?> createArgument(
                String name, ArgumentType<?> type, net.minecraft.resources.Identifier suggestionId) {
            final RequiredArgumentBuilder<CommandSourceStack, ?> builder =
                    Commands.argument(name, type);
            if (suggestionId != null) {
                builder.suggests(SuggestionProviders.cast(
                        SuggestionProviders.getProvider(suggestionId)));
            }
            return builder;
        }

        @Override
        public ArgumentBuilder<CommandSourceStack, ?> configure(
                ArgumentBuilder<CommandSourceStack, ?> builder,
                boolean executable,
                boolean restricted) {
            if (executable) {
                builder.executes(context -> 0);
            }
            if (restricted) {
                builder.requires(source -> false);
            }
            return builder;
        }
    }

    private static boolean isVanilla(Class<?> type) {
        final String name = type.getName();
        return name.startsWith("net.minecraft.") || name.startsWith("com.mojang.");
    }
}
