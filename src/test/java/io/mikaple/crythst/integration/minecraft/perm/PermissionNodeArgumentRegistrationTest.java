package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.builder.ArgumentBuilder;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import com.mojang.brigadier.tree.RootCommandNode;
import io.netty.buffer.Unpooled;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.ScoreHolderArgument;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.RegistryAccess;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.protocol.game.ClientboundCommandsPacket;
import net.minecraft.resources.Identifier;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.flag.FeatureFlags;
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
 * <p>Vanilla clients only know the argument types registered by
 * {@link ArgumentTypeInfos}. A custom wildcard argument therefore makes the
 * {@code /perm} tree impossible for a vanilla client to deserialize. This test
 * walks the real tree and fails if any argument is not a vanilla type.</p>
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

        assertTrue(types.stream().anyMatch(type -> type instanceof ScoreHolderArgument),
                "the /perm tree should use the vanilla score-holder token argument");
        for (ArgumentType<?> type : types) {
            assertTrue(isVanilla(type.getClass()),
                    () -> "custom command argument type would break vanilla clients: "
                            + type.getClass().getName());
            assertDoesNotThrow(() -> ArgumentTypeInfos.byClass(type),
                    () -> "unregistered command argument type: " + type.getClass().getName());
        }
    }

    @Test
    void commandArgumentRegistryHasNoCrythstEntries() {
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
                RegistryAccess.fromRegistryOfRegistries(BuiltInRegistries.REGISTRY),
                FeatureFlags.VANILLA_SET);
        final RootCommandNode<CommandSourceStack> root =
                decoded.getRoot(buildContext, new TestNodeBuilder());

        assertNotNull(root.getChild("perm"), "vanilla command-tree round trip lost /perm");
    }

    private static final class TestNodeInspector
            implements ClientboundCommandsPacket.NodeInspector<CommandSourceStack> {
        @Override
        public Identifier suggestionId(ArgumentCommandNode<CommandSourceStack, ?> node) {
            return null;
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
        public ArgumentBuilder<CommandSourceStack, ?> createArgument(
                String name, ArgumentType<?> type, Identifier suggestionId) {
            return Commands.argument(name, type);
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
