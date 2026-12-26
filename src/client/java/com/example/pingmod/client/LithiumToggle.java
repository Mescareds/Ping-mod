package com.example.pingmod.client;

import com.example.pingmod.PingMod;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Properties;
import net.minecraft.client.Minecraft;

/** Controls Lithium's AI optimization group after a restart. */
public final class LithiumToggle {
    private static final String KEY = "mixin.ai";
    private static Boolean cachedEnabled;
    private static boolean failed;

    private LithiumToggle() {}

    private static Path configPath() {
        return Minecraft.getInstance().gameDirectory.toPath().resolve("config").resolve("lithium.properties");
    }

    public static synchronized boolean isEnabled() {
        if (cachedEnabled == null && !failed) {
            try {
                cachedEnabled = Boolean.parseBoolean(load().getProperty(KEY, "true"));
            } catch (IOException | IllegalArgumentException exception) {
                failed = true;
                PingMod.LOGGER.warn("Could not read Lithium settings.", exception);
            }
        }
        return Boolean.TRUE.equals(cachedEnabled);
    }

    public static synchronized boolean hasError() {
        return failed;
    }

    public static synchronized boolean toggle() {
        try {
            // Read again on explicit clicks so a repaired file can be used immediately.
            Properties properties = load();
            boolean enabled = !Boolean.parseBoolean(properties.getProperty(KEY, "true"));
            properties.setProperty(KEY, Boolean.toString(enabled));
            ConfigFiles.save(configPath(), properties, "Lithium AI settings. Restart Minecraft to apply.");
            cachedEnabled = enabled;
            failed = false;
        } catch (IOException | IllegalArgumentException exception) {
            failed = true;
            PingMod.LOGGER.warn("Could not update Lithium settings.", exception);
        }
        return Boolean.TRUE.equals(cachedEnabled);
    }

    private static Properties load() throws IOException {
        Properties properties = new Properties();
        Path path = configPath();
        if (Files.notExists(path)) return properties;
        try (var input = Files.newInputStream(path)) {
            properties.load(input);
        }
        String value = properties.getProperty(KEY, "true");
        if (!"true".equalsIgnoreCase(value) && !"false".equalsIgnoreCase(value)) {
            throw new IllegalArgumentException("Invalid Lithium AI setting");
        }
        return properties;
    }
}
