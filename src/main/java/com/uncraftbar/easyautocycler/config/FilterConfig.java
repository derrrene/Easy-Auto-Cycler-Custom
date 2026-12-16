package com.uncraftbar.easyautocycler.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.uncraftbar.easyautocycler.EasyAutoCyclerMod;
import com.uncraftbar.easyautocycler.filter.FilterEntry;
import net.minecraft.resources.ResourceLocation;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.IOException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Handles saving and loading filter configurations to/from JSON files
 */
public class FilterConfig {
    private static final String CONFIG_FILE = "config/easyautocycler-filters.json";
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    
    public static class ProfessionProfile {
        public List<FilterData> filters = new ArrayList<>();
        public boolean matchAny = true;
    }

    public static class Config {
        public Map<String, ProfessionProfile> professionProfiles = new LinkedHashMap<>();
        // Legacy flat fields kept only for automatic one-time migration
        public List<FilterData> filters = new ArrayList<>();
        public boolean matchAny = true;
    }
    
    public static class FilterData {
        public boolean enabled = true;
        public String itemId;
        public int minCount = 1;
        public String enchantmentId;
        public int enchantmentLevel = 1;
        public String paymentItemId;
        public boolean anyPaymentItem = false;
        public int maxPrice = 64;
    }
    
    /**
     * Save legacy flat filters under librarian profile.
     */
    public static void saveFilters(List<FilterEntry> filters, boolean matchAny) {
        Map<String, List<FilterEntry>> map = new LinkedHashMap<>();
        map.put("minecraft:librarian", filters);
        Map<String, Boolean> matchMap = new LinkedHashMap<>();
        matchMap.put("minecraft:librarian", matchAny);
        saveProfessionProfiles(map, matchMap);
    }

    /**
     * Save all per-profession filter profiles to configuration file.
     */
    public static void saveProfessionProfiles(
            Map<String, List<FilterEntry>> filtersByProfession,
            Map<String, Boolean> matchAnyByProfession) {
        try {
            Config config = new Config();
            Set<String> keys = new LinkedHashSet<>();
            if (filtersByProfession != null) keys.addAll(filtersByProfession.keySet());
            if (matchAnyByProfession != null) keys.addAll(matchAnyByProfession.keySet());

            int totalFilters = 0;
            for (String key : keys) {
                List<FilterEntry> entries = filtersByProfession != null ? filtersByProfession.get(key) : null;
                boolean matchAny = matchAnyByProfession == null || matchAnyByProfession.getOrDefault(key, true);
                if ((entries == null || entries.isEmpty()) && matchAny) {
                    continue;
                }

                ProfessionProfile profile = new ProfessionProfile();
                profile.matchAny = matchAny;
                if (entries != null) {
                    for (FilterEntry filter : entries) {
                        FilterData data = new FilterData();
                        data.enabled = filter.isEnabled();
                        data.itemId = filter.getItemId() != null ? filter.getItemId().toString() : null;
                        data.minCount = filter.getMinCount();
                        data.enchantmentId = filter.getEnchantmentId() != null ? filter.getEnchantmentId().toString() : null;
                        data.enchantmentLevel = filter.getEnchantmentLevel();
                        data.paymentItemId = filter.getPaymentItemId() != null ? filter.getPaymentItemId().toString() : null;
                        data.anyPaymentItem = filter.isAnyPaymentItem();
                        data.maxPrice = filter.getMaxPrice();
                        profile.filters.add(data);
                        totalFilters++;
                    }
                }
                config.professionProfiles.put(key, profile);
            }

            File configFile = new File(CONFIG_FILE);
            File parent = configFile.getParentFile();
            if (parent != null) parent.mkdirs();

            try (FileWriter writer = new FileWriter(configFile)) {
                GSON.toJson(config, writer);
            }

            EasyAutoCyclerMod.LOGGER.info("Saved {} filters across {} profession profile(s)",
                    totalFilters, config.professionProfiles.size());

        } catch (IOException e) {
            EasyAutoCyclerMod.LOGGER.error("Failed to save filter configuration", e);
        }
    }

    /**
     * Load filters from configuration file, migrating legacy flat filters to minecraft:librarian if needed.
     */
    public static Config loadFilters() {
        File configFile = new File(CONFIG_FILE);

        if (!configFile.exists()) {
            EasyAutoCyclerMod.LOGGER.info("No filter configuration file found, starting with empty filters");
            return new Config();
        }

        try (FileReader reader = new FileReader(configFile)) {
            Config config = GSON.fromJson(reader, Config.class);
            if (config == null) {
                EasyAutoCyclerMod.LOGGER.warn("Configuration file was empty or invalid, starting with empty filters");
                return new Config();
            }
            if (config.professionProfiles == null) {
                config.professionProfiles = new LinkedHashMap<>();
            }
            if (config.filters == null) {
                config.filters = new ArrayList<>();
            }
            // Migrate legacy flat list into minecraft:librarian
            if (config.professionProfiles.isEmpty() && !config.filters.isEmpty()) {
                ProfessionProfile migrated = new ProfessionProfile();
                migrated.filters = new ArrayList<>(config.filters);
                migrated.matchAny = config.matchAny;
                config.professionProfiles.put("minecraft:librarian", migrated);
                EasyAutoCyclerMod.LOGGER.info("Migrated {} legacy filters to minecraft:librarian profile", migrated.filters.size());
            }

            EasyAutoCyclerMod.LOGGER.info("Loaded {} profession filter profile(s)", config.professionProfiles.size());
            return config;

        } catch (IOException | RuntimeException e) {
            EasyAutoCyclerMod.LOGGER.error("Failed to load filter configuration", e);
            return new Config();
        }
    }
    
    /**
     * Convert FilterData back to FilterEntry
     */
    public static List<FilterEntry> dataToFilters(List<FilterData> filterData) {
        List<FilterEntry> filters = new ArrayList<>();
        
        for (FilterData data : filterData) {
            if (data == null) continue;
            FilterEntry filter = new FilterEntry();
            filter.setEnabled(data.enabled);
            filter.setMinCount(Math.max(1, data.minCount));
            filter.setEnchantmentLevel(Math.max(1, data.enchantmentLevel));
            filter.setAnyPaymentItem(data.anyPaymentItem);
            filter.setMaxPrice(Math.max(1, Math.min(64, data.maxPrice)));
            
            if (data.itemId != null && !data.itemId.isEmpty()) {
                try {
                    filter.setItemId(ResourceLocation.parse(data.itemId));
                } catch (Exception e) {
                    EasyAutoCyclerMod.LOGGER.warn("Invalid item ID in config: {}", data.itemId);
                }
            }
            
            if (data.enchantmentId != null && !data.enchantmentId.isEmpty()) {
                try {
                    filter.setEnchantmentId(ResourceLocation.parse(data.enchantmentId));
                } catch (Exception e) {
                    EasyAutoCyclerMod.LOGGER.warn("Invalid enchantment ID in config: {}", data.enchantmentId);
                }
            }
            
            if (data.paymentItemId != null && !data.paymentItemId.isEmpty()) {
                try {
                    filter.setPaymentItemId(ResourceLocation.parse(data.paymentItemId));
                } catch (Exception e) {
                    EasyAutoCyclerMod.LOGGER.warn("Invalid payment item ID in config: {}", data.paymentItemId);
                }
            }
            
            filters.add(filter);
        }
        
        return filters;
    }
}