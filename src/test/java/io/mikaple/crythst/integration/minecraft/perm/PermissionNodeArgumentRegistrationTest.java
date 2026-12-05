package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.arguments.ScoreHolderArgument;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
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

    private static boolean isVanilla(Class<?> type) {
        final String name = type.getName();
        return name.startsWith("net.minecraft.") || name.startsWith("com.mojang.");
    }
}
