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
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.Objects;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.function.UnaryOperator;

/**
 * A small JSON-backed configuration file.
 *
 * <p>The API intentionally stays out of Minecraft and out of the command layer:
 * any class with Gson-compatible fields can be used. Typical use:</p>
 *
 * <pre>{@code
 * ConfigFile<MyConfig> config = ConfigFile.of(
 *         configDir.resolve("mymod.json"), MyConfig.class, MyConfig::new)
 *         .withSanitizer(MyConfig::sanitise)
 *         .withPreserveUnknownFields(true);
 *
 * MyConfig values = config.load();
 * config.update(values);
 * }</pre>
 *
 * <p>Writes are atomic when the filesystem supports it. A malformed file is
 * moved aside with a {@code .corrupt-<timestamp>} suffix and defaults are
 * written, so a typo cannot permanently break startup. Unknown top-level keys
 * can be preserved across saves for forward compatibility.</p>
 *
 * @param <T> configuration value type
 */
public final class ConfigFile<T> {
    private static final Gson DEFAULT_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private final Path path;
    private final Class<T> type;
    private final Supplier<T> defaults;
    private final CopyOnWriteArrayList<Consumer<T>> listeners = new CopyOnWriteArrayList<>();

    private Gson gson = DEFAULT_GSON;
    private UnaryOperator<T> sanitizer = UnaryOperator.identity();
    private boolean preserveUnknownFields = true;
    private boolean backupCorruptFiles = true;

    private volatile T value;
    private volatile JsonObject lastRaw;

    private ConfigFile(Path path, Class<T> type, Supplier<T> defaults) {
        this.path = Objects.requireNonNull(path, "path").toAbsolutePath().normalize();
        this.type = Objects.requireNonNull(type, "type");
        this.defaults = Objects.requireNonNull(defaults, "defaults");
    }

    /** Creates a config file backed by a Gson-serialisable type. */
    public static <T> ConfigFile<T> of(Path path, Class<T> type, Supplier<T> defaults) {
        return new ConfigFile<>(path, type, defaults);
    }

    /** Overrides the Gson instance used for this file. */
    public ConfigFile<T> withGson(Gson gson) {
        this.gson = Objects.requireNonNull(gson, "gson");
        return this;
    }

    /** Applies a deterministic validation/normalisation pass on every load. */
    public ConfigFile<T> withSanitizer(UnaryOperator<T> sanitizer) {
        this.sanitizer = sanitizer == null ? UnaryOperator.identity() : sanitizer;
        return this;
    }

    /** Keeps unknown top-level keys when the file is written. */
    public ConfigFile<T> withPreserveUnknownFields(boolean value) {
        this.preserveUnknownFields = value;
        return this;
    }

    /** Moves a corrupt file aside before writing defaults. */
    public ConfigFile<T> withBackupCorruptFiles(boolean value) {
        this.backupCorruptFiles = value;
        return this;
    }

    public Path path() {
        return path;
    }

    public Class<T> type() {
        return type;
    }

    /** The currently loaded value, or {@code null} before {@link #load()}. */
    public T get() {
        return value;
    }

    /** Registers a change listener; the handle removes it when closed. */
    public AutoCloseable addListener(Consumer<T> listener) {
        Objects.requireNonNull(listener, "listener");
        listeners.add(listener);
        return () -> listeners.remove(listener);
    }

    /**
     * Loads the file, creating defaults when absent or corrupt.
     *
     * @return the loaded (sanitised) value
     */
    public synchronized T load() {
        if (!Files.isRegularFile(path)) {
            final T fresh = sanitize(defaults.get());
            value = fresh;
            lastRaw = new JsonObject();
            saveLocked(fresh);
            return fresh;
        }

        try (Reader reader = Files.newBufferedReader(path)) {
            final JsonElement parsed = JsonParser.parseReader(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                throw new IllegalArgumentException("config root must be a JSON object");
            }
            final JsonObject raw = parsed.getAsJsonObject();
            final T loaded = sanitize(gson.fromJson(raw, type));
            value = loaded == null ? sanitize(defaults.get()) : loaded;
            lastRaw = raw.deepCopy();
            notifyListeners(value);
            return value;
        } catch (IOException | RuntimeException failure) {
            Crythst.LOGGER.warn("Could not read config {}; restoring defaults", path, failure);
            backupCorrupt();
            final T fresh = sanitize(defaults.get());
            value = fresh;
            lastRaw = new JsonObject();
            saveLocked(fresh);
            return fresh;
        }
    }

    /** Reloads the file from disk. */
    public T reload() {
        return load();
    }

    /**
     * Replaces the in-memory value without writing it. Call {@link #save()}
     * afterwards when persistence is wanted.
     */
    public synchronized void set(T newValue) {
        value = sanitize(newValue);
        notifyListeners(value);
    }

    /** Replaces the in-memory value and writes it immediately. */
    public synchronized void update(T newValue) {
        set(newValue);
        save();
    }

    /** Writes the current in-memory value atomically. */
    public synchronized void save() {
        if (value == null) {
            value = sanitize(defaults.get());
        }
        saveLocked(value);
    }

    private void saveLocked(T current) {
        final JsonObject encoded = gson.toJsonTree(current).getAsJsonObject();
        if (preserveUnknownFields && lastRaw != null) {
            for (String key : lastRaw.keySet()) {
                if (!encoded.has(key)) {
                    encoded.add(key, lastRaw.get(key).deepCopy());
                }
            }
        }
        try {
            writeAtomic(encoded);
            lastRaw = encoded.deepCopy();
        } catch (IOException failure) {
            Crythst.LOGGER.warn("Could not write config {}", path, failure);
        }
    }

    private void writeAtomic(JsonObject object) throws IOException {
        final Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        final Path directory = parent == null ? path.toAbsolutePath().getParent() : parent;
        final Path temporary = Files.createTempFile(directory, path.getFileName().toString(), ".tmp");
        try {
            try (Writer writer = Files.newBufferedWriter(temporary)) {
                gson.toJson(object, writer);
            }
            try {
                Files.move(temporary, path,
                        StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temporary, path, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    private void backupCorrupt() {
        if (!backupCorruptFiles || !Files.isRegularFile(path)) {
            return;
        }
        final String suffix = ".corrupt-" + Instant.now().toEpochMilli();
        try {
            Files.move(path, path.resolveSibling(path.getFileName() + suffix),
                    StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException failure) {
            Crythst.LOGGER.warn("Could not move corrupt config {} aside", path, failure);
        }
    }

    private T sanitize(T candidate) {
        final T effective = candidate == null ? defaults.get() : candidate;
        final T sanitized = sanitizer.apply(effective);
        return sanitized == null ? effective : sanitized;
    }

    private void notifyListeners(T current) {
        for (Consumer<T> listener : listeners) {
            try {
                listener.accept(current);
            } catch (Throwable failure) {
                Crythst.LOGGER.error("Config listener failed for {}", path, failure);
            }
        }
    }
}
