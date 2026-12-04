package io.mikaple.crythst.api.perm;

/**
 * Wildcard matching and ordering rules for permission nodes.
 *
 * <p>A node is a dot-separated string such as
 * {@code crythst.world.region.create}. The only wildcard character is
 * {@code *}, and it matches <em>any</em> sequence of characters, including
 * dots. This is deliberately not a regular-expression engine:</p>
 *
 * <pre>
 * *                              matches every node
 * crythst.world.*                matches crythst.world.region.create
 * crythst.world.*                does not match crythst.world
 * crythst.*.create               matches crythst.world.region.create
 * crythst.world.region.create    matches only itself
 * </pre>
 *
 * <p>All other characters are literal and matching is case-sensitive. A
 * pattern with no {@code *} is called <em>exact</em> and always outranks a
 * wildcard pattern. Between two wildcard patterns, the one with more literal
 * characters is more specific. Those rules are the only reason a node wins
 * inside one permission source; hierarchy (direct before inherited) is handled
 * by {@link PermissionModel}.</p>
 */
public final class NodePattern {
    private NodePattern() {
    }

    /**
     * Trims and validates a node or permission pattern.
     *
     * @throws IllegalArgumentException when the value is blank or contains
     *                                  whitespace
     */
    public static String normalise(String node) {
        if (node == null) {
            throw new NullPointerException("node");
        }
        final String trimmed = node.trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("permission node must not be blank");
        }
        for (int i = 0; i < trimmed.length(); i++) {
            if (Character.isWhitespace(trimmed.charAt(i))) {
                throw new IllegalArgumentException(
                        "permission node must not contain whitespace: " + node);
            }
        }
        return trimmed;
    }

    /**
     * Tests one pattern against one concrete node. A {@code *} in the pattern
     * matches zero or more characters, including dots.
     */
    public static boolean matches(String pattern, String node) {
        if (pattern == null || node == null) {
            return false;
        }
        int patternIndex = 0;
        int nodeIndex = 0;
        int lastStar = -1;
        int starMatch = 0;
        while (nodeIndex < node.length()) {
            if (patternIndex < pattern.length()
                    && pattern.charAt(patternIndex) != '*'
                    && pattern.charAt(patternIndex) == node.charAt(nodeIndex)) {
                patternIndex++;
                nodeIndex++;
            } else if (patternIndex < pattern.length()
                    && pattern.charAt(patternIndex) == '*') {
                lastStar = patternIndex++;
                starMatch = nodeIndex;
            } else if (lastStar >= 0) {
                patternIndex = lastStar + 1;
                nodeIndex = ++starMatch;
            } else {
                return false;
            }
        }
        while (patternIndex < pattern.length() && pattern.charAt(patternIndex) == '*') {
            patternIndex++;
        }
        return patternIndex == pattern.length();
    }

    /** Whether the pattern contains no wildcard. */
    public static boolean isExact(String pattern) {
        return pattern != null && pattern.indexOf('*') < 0;
    }

    /**
     * Specificity used to choose between two matching entries from the same
     * source. Exact nodes beat every wildcard; otherwise a longer literal part
     * wins, so {@code crythst.world.region.*} beats {@code crythst.world.*}.
     */
    public static int specificity(String pattern) {
        if (pattern == null || pattern.isEmpty()) {
            return 0;
        }
        int stars = 0;
        for (int i = 0; i < pattern.length(); i++) {
            if (pattern.charAt(i) == '*') {
                stars++;
            }
        }
        final int literalCharacters = pattern.length() - stars;
        return (stars == 0 ? 1_000_000 : 0) + literalCharacters;
    }
}
