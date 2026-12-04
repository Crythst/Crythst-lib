package io.mikaple.crythst.api.perm;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodePatternTest {
    @Test
    void starMatchesAnySequenceIncludingDots() {
        assertTrue(NodePattern.matches("*", "crythst.world.region.create"));
        assertTrue(NodePattern.matches("crythst.world.*", "crythst.world.region.create"));
        assertTrue(NodePattern.matches("crythst.world.*", "crythst.world.fill"));
        assertFalse(NodePattern.matches("crythst.world.*", "crythst.world"));
        assertTrue(NodePattern.matches("crythst.*.create", "crythst.world.region.create"));
        assertTrue(NodePattern.matches("crythst.*", "crythst.world.region.create"));
        assertFalse(NodePattern.matches("crythst.world.*", "crythst.worldx.fill"));
    }

    @Test
    void matchingIsCaseSensitiveAndEverythingElseIsLiteral() {
        assertTrue(NodePattern.matches("crythst.world.fill", "crythst.world.fill"));
        assertFalse(NodePattern.matches("crythst.world.fill", "crythst.world.break"));
        assertFalse(NodePattern.matches("Crythst.world.fill", "crythst.world.fill"));
        assertTrue(NodePattern.matches("a*b*c", "axxbyyc"));
        assertTrue(NodePattern.matches("a*b", "ab"));
        assertFalse(NodePattern.matches("a?b", "axb"));
    }

    @Test
    void exactNodesAndLongerLiteralsAreMoreSpecific() {
        assertTrue(NodePattern.isExact("crythst.world.fill"));
        assertFalse(NodePattern.isExact("crythst.world.*"));
        assertTrue(NodePattern.specificity("crythst.world.fill")
                > NodePattern.specificity("crythst.world.*"));
        assertTrue(NodePattern.specificity("crythst.world.region.*")
                > NodePattern.specificity("crythst.world.*"));
        assertTrue(NodePattern.specificity("*")
                < NodePattern.specificity("crythst.*"));
    }

    @Test
    void normaliseTrimsAndRejectsWhitespace() {
        assertEquals("crythst.world.fill", NodePattern.normalise("  crythst.world.fill  "));
        assertThrows(IllegalArgumentException.class, () -> NodePattern.normalise("   "));
        assertThrows(IllegalArgumentException.class, () -> NodePattern.normalise("crythst world fill"));
    }
}
