package io.mikaple.crythst.api.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ConfigFileTest {
    @TempDir
    Path directory;

    @Test
    void missingFileCreatesDefaultsAndCurrentValue() throws Exception {
        final Path path = directory.resolve("config.json");
        final ConfigFile<TestConfig> file = ConfigFile.of(path, TestConfig.class, TestConfig::new);

        final TestConfig loaded = file.load();

        assertTrue(Files.isRegularFile(path));
        assertEquals(7, loaded.count);
        assertEquals("hello", loaded.name);
    }

    @Test
    void unknownTopLevelKeysArePreservedOnSave() throws Exception {
        final Path path = directory.resolve("config.json");
        Files.writeString(path, """
                {
                  "count": 4,
                  "name": "loaded",
                  "future_key": { "enabled": true }
                }
                """);
        final ConfigFile<TestConfig> file = ConfigFile.of(path, TestConfig.class, TestConfig::new)
                .withPreserveUnknownFields(true);
        final TestConfig loaded = file.load();
        loaded.count = 9;
        file.update(loaded);

        final JsonObject saved = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        assertEquals(9, saved.get("count").getAsInt());
        assertTrue(saved.has("future_key"));
        assertTrue(saved.getAsJsonObject("future_key").get("enabled").getAsBoolean());
    }

    @Test
    void corruptFileIsMovedAsideAndDefaultsAreWritten() throws Exception {
        final Path path = directory.resolve("config.json");
        Files.writeString(path, "{ not json");
        final ConfigFile<TestConfig> file = ConfigFile.of(path, TestConfig.class, TestConfig::new);

        final TestConfig loaded = file.load();

        assertEquals(7, loaded.count);
        assertTrue(Files.isRegularFile(path));
        try (var stream = Files.list(directory)) {
            assertTrue(stream.anyMatch(p -> p.getFileName().toString().contains(".corrupt-")));
        }
    }

    @Test
    void sanitizerAndListenersSeeLoadedValues() throws Exception {
        final Path path = directory.resolve("config.json");
        Files.writeString(path, "{\"count\": -4, \"name\": \"\"}");
        final List<Integer> seen = new ArrayList<>();
        final ConfigFile<TestConfig> file = ConfigFile.of(path, TestConfig.class, TestConfig::new)
                .withSanitizer(config -> {
                    config.count = Math.max(1, config.count);
                    if (config.name.isBlank()) {
                        config.name = "default";
                    }
                    return config;
                });
        file.addListener(config -> seen.add(config.count));

        final TestConfig loaded = file.load();

        assertEquals(1, loaded.count);
        assertEquals("default", loaded.name);
        assertEquals(List.of(1), seen);
    }

    @Test
    void setDoesNotWriteUntilSaveOrUpdate() throws Exception {
        final Path path = directory.resolve("config.json");
        final ConfigFile<TestConfig> file = ConfigFile.of(path, TestConfig.class, TestConfig::new);
        file.load();
        file.set(new TestConfig(12, "memory"));

        final JsonObject before = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        assertEquals(7, before.get("count").getAsInt());

        file.update(new TestConfig(13, "disk"));
        final JsonObject after = JsonParser.parseString(Files.readString(path)).getAsJsonObject();
        assertEquals(13, after.get("count").getAsInt());
        assertEquals("disk", after.get("name").getAsString());
    }

    @Test
    void managerRejectsInvalidNamesAndLoadsEveryConfig() throws Exception {
        final ConfigManager manager = new ConfigManager(directory);
        final ConfigFile<TestConfig> one = manager.register("one", TestConfig.class, TestConfig::new);
        final ConfigFile<OtherConfig> two = manager.register("nested/two", OtherConfig.class,
                OtherConfig::new);

        manager.loadAll();
        assertTrue(Files.isRegularFile(one.path()));
        assertTrue(Files.isRegularFile(two.path()));
        assertFalse(manager.get("missing").isPresent());
        assertTrue(manager.get("one").isPresent());
        assertEquals(2, manager.files().size());
        assertThrowsInvalid(() -> manager.register("one", OtherConfig.class, OtherConfig::new));
        assertThrowsInvalid(() -> manager.register("../escape", TestConfig.class, TestConfig::new));
    }

    @Test
    void jsonConfigsOneShotRoundTrip() throws Exception {
        final Path path = directory.resolve("one-shot.json");
        JsonConfigs.save(path, new TestConfig(21, "one-shot"));

        final TestConfig loaded = JsonConfigs.load(path, TestConfig.class, TestConfig::new);

        assertEquals(21, loaded.count);
        assertEquals("one-shot", loaded.name);
        assertEquals(21, JsonConfigs.readObject(path).get("count").getAsInt());
    }

    private static void assertThrowsInvalid(Runnable action) {
        boolean threw = false;
        try {
            action.run();
        } catch (IllegalArgumentException | IllegalStateException expected) {
            threw = true;
        }
        assertTrue(threw);
    }

    public static final class TestConfig {
        public int count = 7;
        public String name = "hello";

        public TestConfig() {
        }

        public TestConfig(int count, String name) {
            this.count = count;
            this.name = name;
        }
    }

    public static final class OtherConfig {
        public boolean enabled = true;
    }
}
