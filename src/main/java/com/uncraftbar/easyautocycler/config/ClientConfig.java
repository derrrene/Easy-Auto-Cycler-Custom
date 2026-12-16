package com.uncraftbar.easyautocycler.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.uncraftbar.easyautocycler.EasyAutoCyclerMod;
import org.jetbrains.annotations.Nullable;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.Locale;

/** Loader-independent client preferences that are reloaded when a merchant screen opens. */
public final class ClientConfig {
    private static final File CONFIG_FILE = new File("config/easyautocycler-client.json");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    @Nullable private static Config cachedConfig;
    private static long cachedLastModified = Long.MIN_VALUE;

    private ClientConfig() {}

    public enum ButtonLocation {
        TOP_LEFT,
        TOP_RIGHT,
        NONE
    }

    public static final class Config {
        public String buttonLocation = ButtonLocation.TOP_LEFT.name();
        public int buttonOffsetX = 0;
        public int buttonOffsetY = 0;
        public int cycleDelayTicks = 0;
        public int quitAfterSeconds = 0;
        public int maxCycles = 0;
        public int packetTimeoutSeconds = 5;

        public ButtonLocation parsedButtonLocation() {
            if (buttonLocation == null) {
                return ButtonLocation.TOP_LEFT;
            }
            try {
                return ButtonLocation.valueOf(buttonLocation.trim().toUpperCase(Locale.ROOT));
            } catch (RuntimeException ignored) {
                EasyAutoCyclerMod.LOGGER.warn("Unknown button location '{}'; using TOP_LEFT", buttonLocation);
                return ButtonLocation.TOP_LEFT;
            }
        }

        public Config sanitize() {
            if (buttonLocation == null || buttonLocation.isBlank()) {
                buttonLocation = ButtonLocation.TOP_LEFT.name();
            }
            cycleDelayTicks = Math.max(0, Math.min(200, cycleDelayTicks));
            quitAfterSeconds = Math.max(0, Math.min(86400, quitAfterSeconds));
            maxCycles = Math.max(0, Math.min(1_000_000, maxCycles));
            packetTimeoutSeconds = Math.max(1, Math.min(60, packetTimeoutSeconds));
            return this;
        }

        public Config copy() {
            Config copy = new Config();
            copy.buttonLocation = this.buttonLocation;
            copy.buttonOffsetX = this.buttonOffsetX;
            copy.buttonOffsetY = this.buttonOffsetY;
            copy.cycleDelayTicks = this.cycleDelayTicks;
            copy.quitAfterSeconds = this.quitAfterSeconds;
            copy.maxCycles = this.maxCycles;
            copy.packetTimeoutSeconds = this.packetTimeoutSeconds;
            return copy;
        }
    }

    public static Config load() {
        if (!CONFIG_FILE.exists()) {
            Config defaults = new Config().sanitize();
            save(defaults);
            return defaults;
        }

        long mtime = CONFIG_FILE.lastModified();
        if (cachedConfig != null && mtime == cachedLastModified) {
            return cachedConfig.copy();
        }

        try (FileReader reader = new FileReader(CONFIG_FILE)) {
            Config config = GSON.fromJson(reader, Config.class);
            Config sanitized = (config == null ? new Config() : config).sanitize();
            cachedConfig = sanitized.copy();
            cachedLastModified = CONFIG_FILE.lastModified();
            return sanitized;
        } catch (IOException | RuntimeException exception) {
            EasyAutoCyclerMod.LOGGER.error("Failed to load client configuration", exception);
            return new Config().sanitize();
        }
    }

    public static void save(Config config) {
        if (config == null) {
            config = new Config();
        }
        config.sanitize();
        File parent = CONFIG_FILE.getParentFile();
        if (parent != null) parent.mkdirs();
        try (FileWriter writer = new FileWriter(CONFIG_FILE)) {
            GSON.toJson(config, writer);
            cachedConfig = config.copy();
            cachedLastModified = CONFIG_FILE.lastModified();
        } catch (IOException exception) {
            EasyAutoCyclerMod.LOGGER.error("Failed to create client configuration", exception);
        }
    }
}
