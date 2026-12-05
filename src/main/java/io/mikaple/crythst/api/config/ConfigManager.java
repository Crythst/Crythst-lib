package io.mikaple.crythst.api.config;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.function.Supplier;

/**
 * Small registry of JSON config files under one directory.
 *
 * <p>Useful for a mod with several independent config files or for optional
 * modules that want to expose their own config without inventing another file
 * format.</p>
 *
 * <pre>{@code
 * ConfigManager configs = new ConfigManager(configDir.resolve("mymod"));
 * ConfigFile<MainConfig> main = configs.register("main", MainConfig.class, MainConfig::new);
 * ConfigFile<WorldConfig> world = configs.register("world", WorldConfig.class, WorldConfig::new);
 * configs.loadAll();
 * }</pre>
 */
public final class ConfigManager {
    private final java.nio.file.Path directory;
    private final Map<String, ConfigFile<?>> files = new LinkedHashMap<>();

    public ConfigManager(java.nio.file.Path directory) {
        this.directory = Objects.requireNonNull(directory, "directory")
                .toAbsolutePath().normalize();
    }

    /** Directory containing all managed JSON files. */
    public java.nio.file.Path directory() {
        return directory;
    }

    /**
     * Registers one named config. Names are relative paths without the
     * {@code .json} suffix. Re-registering the same name returns the original
     * handle and does not change its type.
     */
    @SuppressWarnings("unchecked")
    public synchronized <T> ConfigFile<T> register(String name, Class<T> type,
                                                   Supplier<T> defaults) {
        final String safeName = validateName(name);
        final ConfigFile<?> existing = files.get(safeName);
        if (existing != null) {
            if (!existing.type().equals(type)) {
                throw new IllegalStateException("Config '" + safeName + "' already uses "
                        + existing.type().getName());
            }
            return (ConfigFile<T>) existing;
        }
        final ConfigFile<T> created = ConfigFile.of(
                directory.resolve(safeName + ".json"), type, defaults);
        files.put(safeName, created);
        return created;
    }

    /** Looks up one registered config by name. */
    public synchronized Optional<ConfigFile<?>> get(String name) {
        return Optional.ofNullable(files.get(validateName(name)));
    }

    /** All registered configs by relative name. */
    public synchronized Map<String, ConfigFile<?>> files() {
        return Collections.unmodifiableMap(new LinkedHashMap<>(files));
    }

    /** Loads every registered file. */
    public synchronized void loadAll() {
        for (ConfigFile<?> file : files.values()) {
            file.load();
        }
    }

    /** Reloads every registered file. */
    public synchronized void reloadAll() {
        loadAll();
    }

    /** Writes every registered file. */
    public synchronized void saveAll() {
        for (ConfigFile<?> file : files.values()) {
            file.save();
        }
    }

    private static String validateName(String name) {
        Objects.requireNonNull(name, "name");
        final String normalized = name.trim().replace('\\', '/');
        if (normalized.isEmpty()
                || normalized.startsWith("/")
                || normalized.contains("..")
                || normalized.endsWith(".json")
                || normalized.chars().anyMatch(ch -> ch == ':' || ch == '\0')) {
            throw new IllegalArgumentException("Invalid config name: " + name);
        }
        return normalized;
    }
}
