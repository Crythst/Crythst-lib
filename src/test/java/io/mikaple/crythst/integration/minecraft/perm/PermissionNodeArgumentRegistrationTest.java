package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.tree.ArgumentCommandNode;
import com.mojang.brigadier.tree.CommandNode;
import net.minecraft.SharedConstants;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.synchronization.ArgumentTypeInfo;
import net.minecraft.commands.synchronization.ArgumentTypeInfos;
import net.minecraft.server.Bootstrap;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression coverage for command-tree serialization. The original wildcard
 * parser parsed correctly but the client could not receive the tree because
 * {@link ArgumentTypeInfos} had no metadata for the custom argument class.
 *
 * <p>Fabric's {@code ArgumentTypeRegistry} injects that metadata through a
 * mixin. Plain JUnit runs do not apply Fabric mixins, so this test performs the
 * same class-map update directly before walking the real {@code /perm} tree.</p>
 */
class PermissionNodeArgumentRegistrationTest {
    @BeforeAll
    static void bootstrapAndRegisterMetadata() throws Exception {
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
        registerMetadata();
    }

    @Test
    void everyPermArgumentTypeIsRecognizedByTheCommandSerializer() {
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

        assertTrue(types.stream().anyMatch(type -> type instanceof PermissionNodeArgument),
                "the /perm tree should contain the wildcard permission-node argument");
        for (ArgumentType<?> type : types) {
            assertTrue(ArgumentTypeInfos.isClassRecognized(type.getClass()),
                    () -> "unregistered command argument type: " + type.getClass().getName());
        }
    }

    @Test
    void serializerProducesATemplateForTheWildcardArgument() {
        final ArgumentTypeInfo<PermissionNodeArgument, ?> info =
                ArgumentTypeInfos.byClass(PermissionNodeArgument.node());
        final ArgumentTypeInfo.Template<PermissionNodeArgument> template =
                info.unpack(PermissionNodeArgument.node());

        assertSame(info, template.type());
        assertSame(PermissionNodeArgument.node(), template.instantiate(null));
    }

    @SuppressWarnings("unchecked")
    private static void registerMetadata() throws Exception {
        final Field byClass = ArgumentTypeInfos.class.getDeclaredField("BY_CLASS");
        byClass.setAccessible(true);
        final Map<Class<?>, ArgumentTypeInfo<?, ?>> metadata =
                (Map<Class<?>, ArgumentTypeInfo<?, ?>>) byClass.get(null);
        metadata.put(PermissionNodeArgument.class, PermissionNodeArgument.serializer());
    }
}
