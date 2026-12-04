package io.mikaple.crythst.api.perm;

import org.jetbrains.annotations.Nullable;

import java.util.Collections;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;

/**
 * Optional context attached to a permission query or permission entry.
 *
 * <p>The built-in keys are {@link #DIMENSION}, {@link #WORLD} and
 * {@link #REGION}; extra keys are allowed so future modules can add region or
 * plot identifiers without changing the permission model. Context values use
 * the same simple {@code *} wildcard as nodes, for example:</p>
 *
 * <pre>
 * entry context:    dimension = minecraft:overworld
 * query context:    dimension = minecraft:overworld   -> matches
 * entry context:    dimension = minecraft:*
 * query context:    dimension = minecraft:the_nether  -> matches
 * entry context:    dimension = minecraft:overworld
 * query context:    {}                                 -> does not match
 * </pre>
 *
 * <p>An entry with an empty context applies everywhere. A query may carry more
 * keys than the entry requires; only the keys present on the entry are
 * checked.</p>
 */
public final class PermissionContext {
    public static final String DIMENSION = "dimension";
    public static final String WORLD = "world";
    public static final String REGION = "region";

    private static final PermissionContext EMPTY = new PermissionContext(Map.of());

    private final Map<String, String> values;

    private PermissionContext(Map<String, String> values) {
        this.values = values;
    }

    /** A context with no requirements. */
    public static PermissionContext empty() {
        return EMPTY;
    }

    /** Creates a context from a map. A {@code null} map means empty. */
    public static PermissionContext of(@Nullable Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            return EMPTY;
        }
        final TreeMap<String, String> sorted = new TreeMap<>();
        for (Map.Entry<String, String> entry : values.entrySet()) {
            sorted.put(normaliseKey(entry.getKey()), normaliseValue(entry.getValue()));
        }
        return new PermissionContext(Collections.unmodifiableMap(sorted));
    }

    /** A context containing only a dimension id. */
    public static PermissionContext dimension(String dimension) {
        return empty().with(DIMENSION, dimension);
    }

    /** A context containing only a world id. */
    public static PermissionContext world(String world) {
        return empty().with(WORLD, world);
    }

    /** A context containing only a region id. */
    public static PermissionContext region(String region) {
        return empty().with(REGION, region);
    }

    /** Returns a copy with one extra key. */
    public PermissionContext with(String key, String value) {
        final TreeMap<String, String> copy = new TreeMap<>(values);
        copy.put(normaliseKey(key), normaliseValue(value));
        return new PermissionContext(Collections.unmodifiableMap(copy));
    }

    /** Immutable, key-sorted view of this context. */
    public Map<String, String> values() {
        return values;
    }

    /** Looks up one exact key. */
    public @Nullable String get(String key) {
        return values.get(key);
    }

    public boolean isEmpty() {
        return values.isEmpty();
    }

    /**
     * Tests whether a query context satisfies the requirements of this entry
     * context.
     */
    public boolean matches(@Nullable PermissionContext query) {
        if (values.isEmpty()) {
            return true;
        }
        final PermissionContext actual = query == null ? EMPTY : query;
        for (Map.Entry<String, String> required : values.entrySet()) {
            final String requiredKey = required.getKey();
            final String requiredValue = required.getValue();
            if ("*".equals(requiredKey)) {
                boolean any = false;
                for (String queryValue : actual.values.values()) {
                    if (NodePattern.matches(requiredValue, queryValue)) {
                        any = true;
                        break;
                    }
                }
                if (!any) {
                    return false;
                }
                continue;
            }
            final String queryValue = actual.values.get(requiredKey);
            if (queryValue == null || !NodePattern.matches(requiredValue, queryValue)) {
                return false;
            }
        }
        return true;
    }

    /** Stable diagnostics form, for example {@code {dimension=minecraft:overworld}}. */
    public String describe() {
        if (values.isEmpty()) {
            return "{}";
        }
        final StringBuilder out = new StringBuilder("{");
        boolean first = true;
        for (Map.Entry<String, String> entry : values.entrySet()) {
            if (!first) {
                out.append(", ");
            }
            first = false;
            out.append(entry.getKey()).append('=').append(entry.getValue());
        }
        return out.append('}').toString();
    }

    @Override
    public boolean equals(Object other) {
        return other instanceof PermissionContext context && values.equals(context.values);
    }

    @Override
    public int hashCode() {
        return values.hashCode();
    }

    @Override
    public String toString() {
        return describe();
    }

    private static String normaliseKey(String key) {
        final String trimmed = Objects.requireNonNull(key, "context key").trim();
        if (trimmed.isEmpty()) {
            throw new IllegalArgumentException("context key must not be blank");
        }
        return trimmed;
    }

    private static String normaliseValue(String value) {
        return Objects.requireNonNull(value, "context value").trim();
    }
}
