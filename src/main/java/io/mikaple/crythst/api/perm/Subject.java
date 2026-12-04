package io.mikaple.crythst.api.perm;

import org.jetbrains.annotations.Nullable;

import java.util.Locale;
import java.util.Objects;
import java.util.UUID;

/**
 * A permission holder: either a player {@link User} identified by UUID, or a
 * named {@link Group}.
 *
 * <p>Users keep an optional display name. The UUID is the stable identity; the
 * name is only for lookup and diagnostics. Group names are lower-case stable
 * strings such as {@code default} or {@code builder}.</p>
 */
public sealed interface Subject permits Subject.User, Subject.Group {
    /** Stable identifier within its kind. */
    String id();

    /** Whether this subject is a user or a group. */
    Kind kind();

    /** The two subject kinds. */
    enum Kind {
        USER,
        GROUP
    }

    /** A player subject. The name may be {@code null}. */
    record User(UUID uuid, @Nullable String name) implements Subject {
        public User {
            uuid = Objects.requireNonNull(uuid, "uuid");
            name = cleanName(name);
        }

        @Override
        public Kind kind() {
            return Kind.USER;
        }

        @Override
        public String id() {
            return uuid.toString();
        }

        /** Human-readable form used by {@code /perm} and explain output. */
        public String displayName() {
            return name == null ? uuid.toString() : name + " (" + uuid + ")";
        }
    }

    /** A group subject. Names are trimmed and lower-cased. */
    record Group(String name) implements Subject {
        public Group {
            name = normaliseGroupName(name);
        }

        @Override
        public Kind kind() {
            return Kind.GROUP;
        }

        @Override
        public String id() {
            return name;
        }

        /** Human-readable form used by {@code /perm} and explain output. */
        public String displayName() {
            return name;
        }
    }

    static User user(UUID uuid) {
        return new User(uuid, null);
    }

    static User user(UUID uuid, @Nullable String name) {
        return new User(uuid, name);
    }

    static Group group(String name) {
        return new Group(name);
    }

    /**
     * Normalises and validates a group name. Only letters, digits, dot,
     * dash and underscore are accepted so names stay safe in JSON and command
     * arguments.
     */
    static String normaliseGroupName(String name) {
        if (name == null) {
            throw new NullPointerException("name");
        }
        final String normalised = name.trim().toLowerCase(Locale.ROOT);
        if (normalised.isEmpty()) {
            throw new IllegalArgumentException("group name must not be blank");
        }
        for (int i = 0; i < normalised.length(); i++) {
            final char c = normalised.charAt(i);
            final boolean allowed = (c >= 'a' && c <= 'z')
                    || (c >= '0' && c <= '9')
                    || c == '.' || c == '-' || c == '_';
            if (!allowed) {
                throw new IllegalArgumentException(
                        "group name may only contain letters, digits, '.', '-' and '_': " + name);
            }
        }
        return normalised;
    }

    private static @Nullable String cleanName(@Nullable String name) {
        if (name == null) {
            return null;
        }
        final String trimmed = name.trim();
        return trimmed.isEmpty() ? null : trimmed;
    }
}
