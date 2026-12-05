package io.mikaple.crythst.integration.minecraft.perm;

import com.mojang.brigadier.StringReader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PermissionNodeArgumentTest {
    @Test
    void parsesWildcardNodesThatWordArgumentsReject() throws Exception {
        assertEquals("*", PermissionNodeArgument.node().parse(new StringReader("*")));
        assertEquals("crythst.*", PermissionNodeArgument.node().parse(new StringReader("crythst.*")));
        assertEquals("crythst.world.*",
                PermissionNodeArgument.node().parse(new StringReader("crythst.world.*")));
    }

    @Test
    void stopsAtTheTrailingTrueLiteral() throws Exception {
        final StringReader reader = new StringReader("crythst.world.* true");
        assertEquals("crythst.world.*", PermissionNodeArgument.node().parse(reader));
        assertEquals(" true", reader.getRemaining());
    }
}
