package io.mikaple.crythst.api.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import io.mikaple.crythst.Crythst;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Objects;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * One-shot JSON helpers for callers that do not need a {@link ConfigFile}
 * handle.
 */
public final class JsonConfigs {
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private JsonConfigs() {
    }

    /** Reads a JSON object, or returns an empty object when absent/corrupt. */
    public static JsonObject readObject(Path path) {
        Objects.requireNonNull(path, "path");
        if (!Files.isRegularFile(path)) {
            return new JsonObject();
        }
        try (Reader reader = Files.newBufferedReader(path)) {
            final JsonElement parsed = JsonParser.parseReader(reader);
            return parsed != null && parsed.isJsonObject()
                    ? parsed.getAsJsonObject() : new JsonObject();
        } catch (IOException | RuntimeException failure) {
            Crythst.LOGGER.warn("Could not read JSON config {}", path, failure);
            return new JsonObject();
        }
    }

    /**
     * Loads a typed config without keeping a handle. Missing files return the
     * supplied defaults; corrupt files are logged and also return defaults.
     */
    public static <T> T load(Path path, Class<T> type, Supplier<T> defaults) {
        return load(path, type, defaults, null);
    }

    /** Loads a typed config and applies a normalisation function. */
    public static <T> T load(Path path, Class<T> type, Supplier<T> defaults,
                             UnaryOperator<T> sanitizer) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(type, "type");
        Objects.requireNonNull(defaults, "defaults");
        if (!Files.isRegularFile(path)) {
            final T value = defaults.get();
            save(path, value);
            return value;
        }
        try (Reader reader = Files.newBufferedReader(path)) {
            final T loaded = GSON.fromJson(reader, type);
            final T value = loaded == null ? defaults.get() : loaded;
            return sanitizer == null ? value : sanitizer.apply(value);
        } catch (IOException | RuntimeException failure) {
            Crythst.LOGGER.warn("Could not read JSON config {}; using defaults", path, failure);
            return defaults.get();
        }
    }

    /** Writes an object as pretty JSON. The write is atomic when supported. */
    public static void save(Path path, Object value) {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(value, "value");
        final JsonElement tree = GSON.toJsonTree(value);
        if (!tree.isJsonObject()) {
            throw new IllegalArgumentException("Config value must serialise to a JSON object: "
                    + value.getClass().getName());
        }
        try {
            writeAtomic(path, (JsonObject) tree);
        } catch (IOException failure) {
            Crythst.LOGGER.warn("Could not write JSON config {}", path, failure);
        }
    }

    /** Writes a JSON object atomically when supported. */
    public static void writeAtomic(Path path, JsonObject object) throws IOException {
        Objects.requireNonNull(path, "path");
        Objects.requireNonNull(object, "object");
        final Path parent = path.toAbsolutePath().getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        final Path temporary = Files.createTempFile(parent, path.getFileName().toString(), ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary)) {
                GSON.toJson(object, writer);
            }
            try {
                Files.move(temporary, path,
                        java.nio.file.StandardCopyOption.ATOMIC_MOVE,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            } catch (java.nio.file.AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, path,
                        java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }
}
