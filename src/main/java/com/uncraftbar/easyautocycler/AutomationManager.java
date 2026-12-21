package com.uncraftbar.easyautocycler;

import com.uncraftbar.easyautocycler.config.ClientConfig;
import com.uncraftbar.easyautocycler.config.FilterConfig;
import com.uncraftbar.easyautocycler.filter.FilterEntry;
import com.uncraftbar.easyautocycler.gui.ConfigScreen;
import com.uncraftbar.easyautocycler.gui.FilterEditorScreen;
import com.uncraftbar.easyautocycler.trade.PossibleTradeEntry;
import com.uncraftbar.easyautocycler.trade.VillagerContextTracker;
import com.uncraftbar.easyautocycler.trade.VillagerTradeAnalyzer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MerchantMenu;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.item.trading.MerchantOffers;
import net.minecraft.world.level.Level;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Collectors;

public class AutomationManager {

    public static final AutomationManager INSTANCE = new AutomationManager();
    
    // Load filters and client settings on class initialization
    static {
        INSTANCE.loadFiltersFromConfig();
        INSTANCE.reloadClientSettings();
    }

    private final AtomicBoolean isRunning = new AtomicBoolean(false);
    private boolean waitingForOfferUpdate = false;
    private int waitingForOfferTicks = 0;
    private int currentCycles = 0;
    private long runStartTimeMs = 0L;
    private int delayCountdownTicks = 0;

    // Configurable speed and quit settings (persisted in ClientConfig)
    private int cycleDelayTicks = 0;
    private int quitAfterSeconds = 0;
    private int maxCycles = 0;
    private int packetTimeoutSeconds = 5;

    // Mode constants for cycling
    public static final int MODE_ENCHANTMENT = 0;
    public static final int MODE_ITEM = 1;
    private int cycleMode = MODE_ENCHANTMENT; // Default to enchantment mode
    
    // Legacy fields (kept for backward compatibility)
    @Nullable private Enchantment targetEnchantment = null;
    @Nullable private ResourceLocation targetEnchantmentId = null;
    @Nullable private ResourceLocation targetItemId = null;
    private int maxEmeraldCost = 64;
    private int targetLevel = 1;
    private int targetItemCount = 1;
    
    // Per-profession multi-filter system
    private final Map<String, List<FilterEntry>> filtersByProfession = new LinkedHashMap<>();
    private final Map<String, Boolean> matchAnyByProfession = new LinkedHashMap<>();
    private String activeProfessionKey = "minecraft:librarian";
    private FilterEntry lastMatchedFilter = null;
    private boolean filtersReconciled = false;

    // Mod integration handlers
    private static boolean initialized = false;
    private static boolean easyVillagersLoaded = false;
    private static boolean tradeCyclingLoaded = false;
    private static Object easyVillagersHandler = null;
    private static Object tradeCyclingHandler = null;

    // Handler classes for each mod
    private static class EasyVillagersHandler {
        private final Class<?> buttonClass;
        private final Method canCycleMethod;
        private final Constructor<?> packetConstructor;
        
        public EasyVillagersHandler() throws Exception {
            buttonClass = Class.forName("de.maxhenkel.easyvillagers.gui.CycleTradesButton");
            canCycleMethod = buttonClass.getMethod("canCycle", MerchantMenu.class);
            Class<?> packetClass = Class.forName("de.maxhenkel.easyvillagers.net.MessageCycleTrades");
            packetConstructor = packetClass.getDeclaredConstructor();
        }
        
        public boolean canCycle(MerchantMenu menu) {
            try {
                return (boolean) canCycleMethod.invoke(null, menu);
            } catch (Exception e) {
                EasyAutoCyclerMod.LOGGER.error("Error calling Easy Villagers canCycle", e);
                return false;
            }
        }
        
        public boolean sendCyclePacket() {
            try {
                Object packet = packetConstructor.newInstance();
                PacketDistributor.sendToServer((CustomPacketPayload) packet);
                EasyAutoCyclerMod.LOGGER.trace("Sent Easy Villagers cycle packet");
                return true;
            } catch (Exception e) {
                EasyAutoCyclerMod.LOGGER.error("Failed to send Easy Villagers packet", e);
                return false;
            }
        }
    }

    private static class TradeCyclingHandler {
        private final Class<?> buttonClass;
        private final Method canCycleMethod;
        private final Constructor<?> packetConstructor;
        
        public TradeCyclingHandler() throws Exception {
            buttonClass = Class.forName("de.maxhenkel.tradecycling.gui.CycleTradesButton");
            canCycleMethod = buttonClass.getMethod("canCycle", MerchantMenu.class);
            Class<?> packetClass = Class.forName("de.maxhenkel.tradecycling.net.CycleTradesPacket");
            packetConstructor = packetClass.getDeclaredConstructor();
        }
        
        public boolean canCycle(MerchantMenu menu) {
            try {
                return (boolean) canCycleMethod.invoke(null, menu);
            } catch (Exception e) {
                EasyAutoCyclerMod.LOGGER.error("Error calling Trade Cycling canCycle", e);
                return false;
            }
        }
        
        public boolean sendCyclePacket() {
            try {
                Object packet = packetConstructor.newInstance();
                PacketDistributor.sendToServer((CustomPacketPayload) packet);
                EasyAutoCyclerMod.LOGGER.trace("Sent Trade Cycling cycle packet");
                return true;
            } catch (Exception e) {
                EasyAutoCyclerMod.LOGGER.error("Failed to send Trade Cycling packet", e);
                return false;
            }
        }
    }

    // Initialize mod handlers - call this in mod initialization, not in static initializer
    public static void initialize() {
        if (initialized) return;
        initialized = true;
        
        // Check if mods are actually loaded using ModList
        easyVillagersLoaded = ModList.get().isLoaded("easy_villagers");
        tradeCyclingLoaded = ModList.get().isLoaded("trade_cycling");
        
        EasyAutoCyclerMod.LOGGER.info("Easy Villagers mod is {}", easyVillagersLoaded ? "loaded" : "not loaded");
        EasyAutoCyclerMod.LOGGER.info("Trade Cycling mod is {}", tradeCyclingLoaded ? "loaded" : "not loaded");
        
        // Initialize handlers for loaded mods
        if (easyVillagersLoaded) {
            try {
                easyVillagersHandler = new EasyVillagersHandler();
                EasyAutoCyclerMod.LOGGER.info("Easy Villagers support enabled");
            } catch (Exception e) {
                easyVillagersLoaded = false;
                EasyAutoCyclerMod.LOGGER.error("Failed to initialize Easy Villagers support: {}", e.getMessage());
            }
        }
        
        if (tradeCyclingLoaded) {
            try {
                tradeCyclingHandler = new TradeCyclingHandler();
                EasyAutoCyclerMod.LOGGER.info("Trade Cycling support enabled");
            } catch (Exception e) {
                tradeCyclingLoaded = false;
                EasyAutoCyclerMod.LOGGER.error("Failed to initialize Trade Cycling support: {}", e.getMessage());
            }
        }
        
        if (!easyVillagersLoaded && !tradeCyclingLoaded) {
            EasyAutoCyclerMod.LOGGER.warn("No supported trading mods detected! This mod requires either Easy Villagers or Trade Cycling.");
        }
    }

    private AutomationManager() {}

    public boolean isRunning() { return isRunning.get(); }
    public int getCurrentCycles() { return currentCycles; }
    public int getCycleDelayTicks() { return cycleDelayTicks; }
    public int getQuitAfterSeconds() { return quitAfterSeconds; }
    public int getMaxCycles() { return maxCycles; }
    public int getPacketTimeoutSeconds() { return packetTimeoutSeconds; }

    public int getElapsedSeconds() {
        if (!isRunning.get() || runStartTimeMs <= 0L) return 0;
        return (int) Math.max(0L, (System.currentTimeMillis() - runStartTimeMs) / 1000L);
    }

    public int getRemainingSeconds() {
        if (quitAfterSeconds <= 0) return 0;
        return Math.max(0, quitAfterSeconds - getElapsedSeconds());
    }

    public void reloadClientSettings() {
        ClientConfig.Config cfg = ClientConfig.load();
        this.cycleDelayTicks = cfg.cycleDelayTicks;
        this.quitAfterSeconds = cfg.quitAfterSeconds;
        this.maxCycles = cfg.maxCycles;
        this.packetTimeoutSeconds = cfg.packetTimeoutSeconds;
        if (this.delayCountdownTicks > this.cycleDelayTicks) {
            this.delayCountdownTicks = this.cycleDelayTicks;
        }
        if (isRunning.get()) {
            checkQuitLimits();
        }
    }

    public void applyClientSettings(int delayTicks, int quitSec, int maxCyc) {
        ClientConfig.Config cfg = ClientConfig.load();
        cfg.cycleDelayTicks = delayTicks;
        cfg.quitAfterSeconds = quitSec;
        cfg.maxCycles = maxCyc;
        ClientConfig.save(cfg);
        this.cycleDelayTicks = cfg.cycleDelayTicks;
        this.quitAfterSeconds = cfg.quitAfterSeconds;
        this.maxCycles = cfg.maxCycles;
        this.packetTimeoutSeconds = cfg.packetTimeoutSeconds;
        if (this.delayCountdownTicks > this.cycleDelayTicks) {
            this.delayCountdownTicks = this.cycleDelayTicks;
        }
        if (isRunning.get()) {
            checkQuitLimits();
        }
    }

    public void addFilterAndSave(FilterEntry entry) {
        addFilterAndSave(activeProfessionKey, entry);
    }

    public void addFilterAndSave(String professionKey, FilterEntry entry) {
        if (entry == null || !entry.isValid()) return;
        String key = normalizeProfessionKey(professionKey);
        migrateOldConfigToFilters();
        if (addFilterInternal(key, entry)) {
            saveFiltersToConfig();
            recheckRunningOffers();
        }
    }

    private boolean addFilterInternal(String key, FilterEntry entry) {
        List<FilterEntry> list = filtersByProfession.computeIfAbsent(key, k -> new ArrayList<>());
        for (FilterEntry existing : list) {
            if (existing.isEnabled() == entry.isEnabled()
                    && Objects.equals(existing.getItemId(), entry.getItemId())
                    && existing.getMinCount() == entry.getMinCount()
                    && Objects.equals(existing.getEnchantmentId(), entry.getEnchantmentId())
                    && existing.getEnchantmentLevel() == entry.getEnchantmentLevel()
                    && Objects.equals(existing.getPaymentItemId(), entry.getPaymentItemId())
                    && existing.isAnyPaymentItem() == entry.isAnyPaymentItem()
                    && existing.getMaxPrice() == entry.getMaxPrice()) {
                return false;
            }
        }
        list.add(new FilterEntry(entry));
        return true;
    }

    /**
     * Moves any filters stored under a profession that cannot offer them (e.g. migrated from
     * legacy flat config into librarian) into the profession that actually offers the trade.
     */
    public boolean reconcileMismatchedProfessionFilters(@Nullable Level level) {
        if (filtersReconciled || level == null) return false;
        if (filtersByProfession.isEmpty()) {
            filtersReconciled = true;
            return false;
        }

        Map<String, List<PossibleTradeEntry>> tradesCache = new LinkedHashMap<>();
        boolean changed = false;

        List<Map.Entry<String, List<FilterEntry>>> snapshot = new ArrayList<>(filtersByProfession.entrySet());
        for (Map.Entry<String, List<FilterEntry>> profEntry : snapshot) {
            String profKey = profEntry.getKey();
            List<FilterEntry> list = profEntry.getValue();
            if (list == null || list.isEmpty()) continue;

            List<PossibleTradeEntry> ownTrades = getTradesForKey(profKey, level, tradesCache);
            if (ownTrades.isEmpty()) continue;

            Iterator<FilterEntry> it = list.iterator();
            while (it.hasNext()) {
                FilterEntry filter = it.next();
                VillagerTradeAnalyzer.PriceCheckResult ownRes = VillagerTradeAnalyzer.checkFilterPrice(
                    ownTrades, filter.getItemId(), filter.getEnchantmentId(),
                    filter.getEnchantmentLevel(), filter.getPaymentItemId(), filter.isAnyPaymentItem());
                if (ownRes.tradeOffered()) continue;

                String matchedKey = findOfferingProfessionKey(filter, profKey, level, tradesCache);
                if (matchedKey != null) {
                    it.remove();
                    addFilterInternal(matchedKey, filter);
                    changed = true;
                    EasyAutoCyclerMod.LOGGER.info(
                        "Reassigned mismatched filter '{}' from {} to {}",
                        filter.getDisplayName().getString(), profKey, matchedKey);
                }
            }
        }

        if (changed) {
            filtersByProfession.entrySet().removeIf(e -> e.getValue() == null || e.getValue().isEmpty());
            saveFiltersToConfig();
        }
        filtersReconciled = true;
        return changed;
    }

    private List<PossibleTradeEntry> getTradesForKey(
        String profKey,
        Level level,
        Map<String, List<PossibleTradeEntry>> cache
    ) {
        if (cache.containsKey(profKey)) return cache.get(profKey);
        List<PossibleTradeEntry> trades = List.of();
        if ("minecraft:wandering_trader".equals(profKey)) {
            trades = VillagerTradeAnalyzer.analyzeWanderingTrader(level);
        } else {
            for (VillagerProfession prof : VillagerTradeAnalyzer.getAvailableProfessions()) {
                if (VillagerContextTracker.professionKey(prof, false).equals(profKey)) {
                    trades = VillagerTradeAnalyzer.analyzeProfession(prof, VillagerType.PLAINS, level);
                    break;
                }
            }
        }
        cache.put(profKey, trades);
        return trades;
    }

    @Nullable
    private String findOfferingProfessionKey(
        FilterEntry filter,
        String excludeKey,
        Level level,
        Map<String, List<PossibleTradeEntry>> cache
    ) {
        for (VillagerProfession prof : VillagerTradeAnalyzer.getAvailableProfessions()) {
            String candidateKey = VillagerContextTracker.professionKey(prof, false);
            if (candidateKey.equals(excludeKey)) continue;
            List<PossibleTradeEntry> trades = getTradesForKey(candidateKey, level, cache);
            VillagerTradeAnalyzer.PriceCheckResult res = VillagerTradeAnalyzer.checkFilterPrice(
                trades, filter.getItemId(), filter.getEnchantmentId(),
                filter.getEnchantmentLevel(), filter.getPaymentItemId(), filter.isAnyPaymentItem());
            if (res.tradeOffered()) {
                return candidateKey;
            }
        }
        if (!"minecraft:wandering_trader".equals(excludeKey)) {
            List<PossibleTradeEntry> trades = getTradesForKey("minecraft:wandering_trader", level, cache);
            VillagerTradeAnalyzer.PriceCheckResult res = VillagerTradeAnalyzer.checkFilterPrice(
                trades, filter.getItemId(), filter.getEnchantmentId(),
                filter.getEnchantmentLevel(), filter.getPaymentItemId(), filter.isAnyPaymentItem());
            if (res.tradeOffered()) {
                return "minecraft:wandering_trader";
            }
        }
        return null;
    }

    private static String normalizeProfessionKey(String key) {
        return (key == null || key.isBlank()) ? "minecraft:librarian" : key;
    }
    @Nullable public Enchantment getTargetEnchantment() { return targetEnchantment; }
    @Nullable public ResourceLocation getTargetEnchantmentId() { return targetEnchantmentId; }
    @Nullable public ResourceLocation getTargetItemId() { return targetItemId; }
    public int getMaxEmeraldCost() { return maxEmeraldCost; }
    public int getTargetLevel() { return targetLevel; }
    public int getCycleMode() { return cycleMode; }
    public int getTargetItemCount() { return targetItemCount; }    public void configureTarget(Enchantment enchantment, ResourceLocation enchantmentId, int level, int emeraldCost) {
        this.targetEnchantment = enchantment;
        this.targetEnchantmentId = enchantmentId;
        this.targetLevel = level;
        this.maxEmeraldCost = emeraldCost;
        this.cycleMode = MODE_ENCHANTMENT;
        
        // Create a filter entry for the new filter system
        FilterEntry entry = new FilterEntry();
        entry.setEnchantmentId(enchantmentId);
        entry.setEnchantmentLevel(level);
        entry.setMaxPrice(emeraldCost);
        
        List<FilterEntry> list = filtersByProfession.computeIfAbsent(activeProfessionKey, k -> new ArrayList<>());
        list.clear();
        list.add(entry);
    }

    public void configureTargetItem(ResourceLocation itemId, int itemCount, int emeraldCost) {
        this.targetItemId = itemId;
        this.targetItemCount = itemCount;
        this.maxEmeraldCost = emeraldCost;
        this.cycleMode = MODE_ITEM;
        
        // Create a filter entry for the new filter system
        FilterEntry entry = new FilterEntry();
        entry.setItemId(itemId);
        entry.setMinCount(itemCount);
        entry.setMaxPrice(emeraldCost);
        
        List<FilterEntry> list = filtersByProfession.computeIfAbsent(activeProfessionKey, k -> new ArrayList<>());
        list.clear();
        list.add(entry);
    }
    
    // Per-profession filter getters and setters
    public List<FilterEntry> getFilterEntries() {
        return getFilterEntries(activeProfessionKey);
    }

    public List<FilterEntry> getFilterEntries(String professionKey) {
        migrateOldConfigToFilters();
        List<FilterEntry> list = filtersByProfession.get(normalizeProfessionKey(professionKey));
        if (list == null) return new ArrayList<>();
        List<FilterEntry> copy = new ArrayList<>(list.size());
        for (FilterEntry entry : list) {
            copy.add(new FilterEntry(entry));
        }
        return copy;
    }

    public void setFilterEntries(List<FilterEntry> entries) {
        setFilterEntries(activeProfessionKey, entries);
    }

    public void setFilterEntries(String professionKey, List<FilterEntry> entries) {
        String key = normalizeProfessionKey(professionKey);
        if (entries == null || entries.isEmpty()) {
            filtersByProfession.remove(key);
        } else {
            List<FilterEntry> copy = new ArrayList<>(entries.size());
            for (FilterEntry entry : entries) {
                copy.add(new FilterEntry(entry));
            }
            filtersByProfession.put(key, copy);
        }
        this.targetEnchantment = null;
        this.targetEnchantmentId = null;
        this.targetItemId = null;
        saveFiltersToConfig();
        recheckRunningOffers();
    }

    public boolean isMatchAny() {
        return isMatchAny(activeProfessionKey);
    }

    public boolean isMatchAny(String professionKey) {
        return matchAnyByProfession.getOrDefault(normalizeProfessionKey(professionKey), true);
    }

    public void setMatchAny(boolean matchAny) {
        setMatchAny(activeProfessionKey, matchAny);
    }

    public void setMatchAny(String professionKey, boolean matchAny) {
        matchAnyByProfession.put(normalizeProfessionKey(professionKey), matchAny);
    }

    public Map<String, List<FilterEntry>> getAllFiltersByProfession() {
        migrateOldConfigToFilters();
        Map<String, List<FilterEntry>> copy = new LinkedHashMap<>();
        for (Map.Entry<String, List<FilterEntry>> e : filtersByProfession.entrySet()) {
            List<FilterEntry> list = new ArrayList<>(e.getValue().size());
            for (FilterEntry f : e.getValue()) {
                list.add(new FilterEntry(f));
            }
            copy.put(e.getKey(), list);
        }
        return copy;
    }

    public Map<String, Boolean> getAllMatchAnyByProfession() {
        return new LinkedHashMap<>(matchAnyByProfession);
    }

    public void setAllProfessionProfiles(Map<String, List<FilterEntry>> allFilters, Map<String, Boolean> allMatchAny) {
        filtersByProfession.clear();
        matchAnyByProfession.clear();
        if (allFilters != null) {
            for (Map.Entry<String, List<FilterEntry>> e : allFilters.entrySet()) {
                if (e.getValue() != null && !e.getValue().isEmpty()) {
                    List<FilterEntry> copy = new ArrayList<>(e.getValue().size());
                    for (FilterEntry f : e.getValue()) {
                        copy.add(new FilterEntry(f));
                    }
                    filtersByProfession.put(normalizeProfessionKey(e.getKey()), copy);
                }
            }
        }
        if (allMatchAny != null) {
            for (Map.Entry<String, Boolean> e : allMatchAny.entrySet()) {
                if (e.getValue() != null) {
                    matchAnyByProfession.put(normalizeProfessionKey(e.getKey()), e.getValue());
                }
            }
        }
        this.targetEnchantment = null;
        this.targetEnchantmentId = null;
        this.targetItemId = null;
        saveFiltersToConfig();
        recheckRunningOffers();
    }
    
    @Nullable
    public FilterEntry getLastMatchedFilter() {
        return lastMatchedFilter;
    }
    
    /**
     * Migrate from old single-target system to new filter system
     */
    private void migrateOldConfigToFilters() {
        List<FilterEntry> active = filtersByProfession.getOrDefault(activeProfessionKey, List.of());
        if (active.isEmpty() && (targetEnchantment != null || targetItemId != null)) {
            FilterEntry entry = new FilterEntry();
            
            if (targetEnchantment != null) {
                entry.setEnchantmentId(targetEnchantmentId);
                entry.setEnchantmentLevel(targetLevel);
            }
            
            if (targetItemId != null) {
                entry.setItemId(targetItemId);
                entry.setMinCount(targetItemCount);
            }
            
            entry.setMaxPrice(maxEmeraldCost);
            filtersByProfession.computeIfAbsent(activeProfessionKey, k -> new ArrayList<>()).add(entry);
        }
    }

    public void clearTarget() {
        this.targetEnchantment = null;
        this.targetEnchantmentId = null;
        this.targetItemId = null;
        this.filtersByProfession.remove(activeProfessionKey);
        this.lastMatchedFilter = null;
        EasyAutoCyclerMod.LOGGER.info("Cleared target trade for {}.", activeProfessionKey);
        this.sendMessageToPlayer(Component.literal("Cleared target trade. Automation will not stop automatically."));
    }

    public void toggle() { if (isRunning.get()) { stop("Toggled off by user"); } else { start(); } }

    @Nullable
    private MerchantScreen resolveOriginMerchantScreen(@Nullable Screen screen) {
        if (screen instanceof MerchantScreen ms) return ms;
        if (screen instanceof ConfigScreen cs) return cs.getOriginMerchantScreen();
        if (screen instanceof FilterEditorScreen fs) return fs.getOriginMerchantScreen();
        return null;
    }

    @Nullable
    private MerchantMenu resolveActiveMerchantMenu() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null) return null;
        Screen screen = mc.screen;
        if (screen instanceof MerchantScreen ms) return ms.getMenu();
        if ((screen instanceof ConfigScreen || screen instanceof FilterEditorScreen)
                && mc.player.containerMenu instanceof MerchantMenu mm) {
            MerchantScreen origin = resolveOriginMerchantScreen(screen);
            if (origin != null && origin.getMenu() == mm) {
                return mm;
            }
        }
        return null;
    }

    private void recheckRunningOffers() {
        if (!isRunning.get()) return;
        MerchantMenu menu = resolveActiveMerchantMenu();
        if (menu != null) {
            matchesAnyConfiguredTarget(menu.getOffers());
        }
    }

    private void start() {
        Screen currentScreen = Minecraft.getInstance().screen;
        String screenName = (currentScreen != null) ? currentScreen.getClass().getName() : "null";
        EasyAutoCyclerMod.LOGGER.debug("AutomationManager.start(): Checking screen. Current screen is: {}", screenName);
        
        if (!initialized) {
            this.sendMessageToPlayer(Component.literal("§cError: Mod not properly initialized."));
            EasyAutoCyclerMod.LOGGER.error("Cannot start: AutomationManager not initialized");
            return;
        }
        
        if (!easyVillagersLoaded && !tradeCyclingLoaded) {
            this.sendMessageToPlayer(Component.literal("§cError: No supported trading mod detected."));
            EasyAutoCyclerMod.LOGGER.error("Cannot start: No supported trading mod detected");
            return;
        }
        MerchantMenu activeMenu = resolveActiveMerchantMenu();
        if (activeMenu == null) {
            this.sendMessageToPlayer(Component.literal("Error: Villager trade screen not open."));
            EasyAutoCyclerMod.LOGGER.warn("Cannot start: Screen check failed. Screen was: {}", screenName); 
            return; 
        }
        
        MerchantScreen originScreen = resolveOriginMerchantScreen(currentScreen);
        if (!activeMenu.getOffers().isEmpty() && !canCycle(activeMenu)) {
            this.sendMessageToPlayer(Component.translatable("chat.easyautocycler.error.cannot_cycle"));
            EasyAutoCyclerMod.LOGGER.debug("Cannot start cycling: villager trades are locked or cannot cycle");
            return;
        }
        reconcileMismatchedProfessionFilters(Minecraft.getInstance().level);
        VillagerContextTracker.VillagerContext ctx = VillagerContextTracker.INSTANCE.resolveForScreen(originScreen);
        this.activeProfessionKey = ctx.professionKey();

        // Check if we have any filters for this profession
        migrateOldConfigToFilters();
        List<FilterEntry> profFilters = filtersByProfession.getOrDefault(activeProfessionKey, List.of());
        List<FilterEntry> enabledFilters = profFilters.stream()
            .filter(FilterEntry::isEnabled)
            .collect(Collectors.toList());

        if (enabledFilters.isEmpty() && targetEnchantment == null && targetItemId == null) {
            this.sendMessageToPlayer(Component.translatable("chat.easyautocycler.error.noconfig_profession", ctx.displayLabel()));
            EasyAutoCyclerMod.LOGGER.warn("Starting cycle without filters defined for {}.", activeProfessionKey);
        } else if (!enabledFilters.isEmpty() && Minecraft.getInstance().level != null) {
            List<PossibleTradeEntry> profTrades = ctx.wanderingTrader()
                ? VillagerTradeAnalyzer.analyzeWanderingTrader(Minecraft.getInstance().level)
                : VillagerTradeAnalyzer.analyzeProfession(ctx.profession(), ctx.villagerType(), Minecraft.getInstance().level);
            if (!profTrades.isEmpty()) {
                for (FilterEntry filter : enabledFilters) {
                    VillagerTradeAnalyzer.PriceCheckResult res = VillagerTradeAnalyzer.checkFilterPrice(
                        profTrades, filter.getItemId(), filter.getEnchantmentId(),
                        filter.getEnchantmentLevel(), filter.getPaymentItemId(), filter.isAnyPaymentItem());
                    if (res.tradeOffered() && res.enchantLevelAchievable() && filter.getMaxPrice() < res.minPossiblePrice()) {
                        this.sendMessageToPlayer(Component.translatable(
                            "chat.easyautocycler.warn.below_min_price",
                            filter.getDisplayName(), filter.getMaxPrice(), ctx.displayLabel(),
                            res.minPossiblePrice(), res.paymentUnit()));
                    }
                }
            }
        }

        reloadClientSettings();

        if (isRunning.compareAndSet(false, true)) {
            EasyAutoCyclerMod.LOGGER.debug("Starting network-synchronized villager trade cycling for {}.", activeProfessionKey);
            this.sendMessageToPlayer(Component.translatable(
                "chat.easyautocycler.started_profession", ctx.displayLabel(), enabledFilters.size()));
            this.waitingForOfferUpdate = false;
            this.waitingForOfferTicks = 0;
            this.currentCycles = 0;
            this.runStartTimeMs = System.currentTimeMillis();
            this.delayCountdownTicks = 0;
            this.lastMatchedFilter = null;
            evaluateAndMaybeCycle(activeMenu);
        }
    }

    public void stop(String reason) { 
        if (isRunning.compareAndSet(true, false)) { 
            waitingForOfferUpdate = false;
            waitingForOfferTicks = 0;
            delayCountdownTicks = 0;
            EasyAutoCyclerMod.LOGGER.debug("Stopping villager trade cycling. Reason: {}", reason); 
        } 
    }

    // Simplified canCycle method using handlers with fallback between Easy Villagers and Trade Cycling
    public boolean canCycle(AbstractContainerMenu menu) {
        if (!initialized) return false;
        
        if (!(menu instanceof MerchantMenu merchantMenu)) {
            return false;
        }
        
        if (easyVillagersLoaded && easyVillagersHandler != null
                && ((EasyVillagersHandler) easyVillagersHandler).canCycle(merchantMenu)) {
            return true;
        }
        if (tradeCyclingLoaded && tradeCyclingHandler != null
                && ((TradeCyclingHandler) tradeCyclingHandler).canCycle(merchantMenu)) {
            return true;
        }
        
        return false;
    }

    public void clientTick() {
        if (!isRunning.get()) return;
        if (!initialized) {
            stop("Not initialized");
            return;
        }
        
        MerchantMenu menu = resolveActiveMerchantMenu();
        if (menu == null) { 
            stop("Screen closed"); 
            return; 
        }

        if (checkQuitLimits()) {
            return;
        }

        if (waitingForOfferUpdate) {
            waitingForOfferTicks++;
            int timeoutTicks = Math.max(20, packetTimeoutSeconds * 20);
            if (waitingForOfferTicks >= timeoutTicks) {
                this.sendMessageToPlayer(Component.literal("§cTimed out waiting for updated villager trades."));
                EasyAutoCyclerMod.LOGGER.warn("No merchant-offers acknowledgement received after {} ticks", timeoutTicks);
                stop("Merchant offers update timed out");
            }
            return; 
        }

        if (delayCountdownTicks > 0) {
            delayCountdownTicks--;
            if (delayCountdownTicks > 0) {
                return;
            }
        }

        if (currentCycles > 0 && !waitingForOfferUpdate && delayCountdownTicks == 0 && !canCycle(menu)) {
            this.sendMessageToPlayer(Component.translatable("chat.easyautocycler.stopped.locked"));
            playStopSound();
            stop("Villager trades locked");
            return;
        }

        // Normally the merchant-offers packet drives the loop. This tick path
        // handles configured delay countdowns and retries if canCycle was temporarily false.
        evaluateAndMaybeCycle(menu);
    }

    /**
     * Called after vanilla has applied a ClientboundMerchantOffersPacket.
     * The packet itself is the acknowledgement, even if two rolls are identical.
     */
    public void onMerchantOffersUpdated(int containerId) {
        if (!isRunning.get() || !waitingForOfferUpdate) return;

        MerchantMenu menu = resolveActiveMerchantMenu();
        if (menu == null) {
            stop("Screen closed");
            return;
        }

        if (menu.containerId != containerId) return;

        waitingForOfferUpdate = false;
        waitingForOfferTicks = 0;
        EasyAutoCyclerMod.LOGGER.trace("Received merchant-offers acknowledgement for cycle {}", currentCycles);

        if (matchesAnyConfiguredTarget(menu.getOffers())) {
            return;
        }

        if (checkQuitLimits()) {
            return;
        }

        if (cycleDelayTicks > 0) {
            delayCountdownTicks = cycleDelayTicks;
            return;
        }

        sendNextCycleIfReady(menu);
    }

    private void evaluateAndMaybeCycle(MerchantMenu menu) {
        if (!isRunning.get() || waitingForOfferUpdate) return;
        if (checkQuitLimits()) return;
        if (matchesAnyConfiguredTarget(menu.getOffers())) return;
        sendNextCycleIfReady(menu);
    }

    private boolean matchesAnyConfiguredTarget(MerchantOffers offers) {
        // Check for trades using the active profession's filters first
        List<FilterEntry> activeFilters = filtersByProfession.getOrDefault(activeProfessionKey, List.of());
        List<FilterEntry> enabledFilters = new ArrayList<>(activeFilters.size());
        for (FilterEntry entry : activeFilters) {
            if (entry.isEnabled()) {
                enabledFilters.add(entry);
            }
        }

        if (!enabledFilters.isEmpty() && checkTradesWithFilters(offers, enabledFilters)) {
            Component message = Component.empty()
                .append(Component.literal("§aTarget trade found: "))
                .append(this.lastMatchedFilter.getDisplayName());
                
            EasyAutoCyclerMod.LOGGER.debug("Target trade FOUND using filter!");
            this.sendMessageToPlayer(message);
            playSuccessSound();
            stop("Target trade found with filter"); 
            return true;
        }
        // Legacy system support (only if no enabled filters exist)
        else if (enabledFilters.isEmpty()) {
            if (cycleMode == MODE_ENCHANTMENT && targetEnchantment != null && checkTradesForEnchantment(offers)) {
                EasyAutoCyclerMod.LOGGER.debug("Target trade FOUND!");
                this.sendMessageToPlayer(Component.literal("§aTarget trade found!"));
                playSuccessSound();
                stop("Target trade found"); 
                return true; 
            } else if (cycleMode == MODE_ITEM && targetItemId != null && checkTradesForItem(offers)) {
                EasyAutoCyclerMod.LOGGER.debug("Target item trade FOUND!");
                this.sendMessageToPlayer(Component.literal("§aTarget item trade found!"));
                playSuccessSound();
                stop("Target item trade found"); 
                return true; 
            }
        }
        return false;
    }

    private void sendNextCycleIfReady(MerchantMenu menu) {
        if (!isRunning.get() || waitingForOfferUpdate) return;
        boolean useEV = initialized && easyVillagersLoaded && easyVillagersHandler != null
            && ((EasyVillagersHandler) easyVillagersHandler).canCycle(menu);
        boolean useTC = initialized && !useEV && tradeCyclingLoaded && tradeCyclingHandler != null
            && ((TradeCyclingHandler) tradeCyclingHandler).canCycle(menu);

        if (useEV || useTC) {
            // Set the in-flight flag first so an extremely fast integrated-server
            // response cannot be mistaken for an unsolicited offers update.
            waitingForOfferUpdate = true;
            waitingForOfferTicks = 0;
            currentCycles++;
            EasyAutoCyclerMod.LOGGER.trace("Sending cycle trades packet (Cycle {})", currentCycles);

            boolean sent = useEV
                ? ((EasyVillagersHandler) easyVillagersHandler).sendCyclePacket()
                : ((TradeCyclingHandler) tradeCyclingHandler).sendCyclePacket();

            if (!sent) {
                waitingForOfferUpdate = false;
                stop("Network error");
            }
        } else {
            EasyAutoCyclerMod.LOGGER.trace("canCycle() returned false, waiting...");
        }
    }

    private boolean checkQuitLimits() {
        if (!isRunning.get()) return false;
        if (quitAfterSeconds > 0) {
            long elapsedMs = System.currentTimeMillis() - runStartTimeMs;
            if (elapsedMs >= quitAfterSeconds * 1000L) {
                playStopSound();
                sendMessageToPlayer(Component.translatable(
                    "chat.easyautocycler.quit.timeout",
                    quitAfterSeconds,
                    currentCycles
                ));
                stop("Reached time limit");
                return true;
            }
        }
        if (maxCycles > 0 && currentCycles >= maxCycles) {
            playStopSound();
            sendMessageToPlayer(Component.translatable(
                "chat.easyautocycler.quit.max_cycles",
                currentCycles
            ));
            stop("Reached max cycles");
            return true;
        }
        return false;
    }    private boolean checkTradesForEnchantment(MerchantOffers offers) {
        if (targetEnchantment == null) return false;
        for (MerchantOffer offer : offers) { 
            ItemStack resultStack = offer.getResult();
            if (offer.isOutOfStock()) continue;
            
            // Check emerald cost
            ItemStack costA = offer.getCostA();
            ItemStack costB = offer.getCostB();
            
            if (costA.is(Items.EMERALD) && costA.getCount() <= this.maxEmeraldCost) {
                // Cost A is emeralds and within our limit - proceed
            } else if (costB.is(Items.EMERALD) && costB.getCount() <= this.maxEmeraldCost) {
                // Cost B is emeralds and within our limit - proceed
            } else { 
                continue; 
            }
            
            // Check for enchantments - handle books and other items differently
            boolean foundMatchingEnchantment = false;
            
            if (resultStack.is(Items.ENCHANTED_BOOK)) {
                // For enchanted books, check stored enchantments
                ItemEnchantments storedEnchantments = resultStack.get(DataComponents.STORED_ENCHANTMENTS);
                if (storedEnchantments != null && !storedEnchantments.isEmpty()) {
                    for (Holder<Enchantment> enchHolder : storedEnchantments.keySet()) { 
                        Enchantment ench = enchHolder.value();
                        int level = storedEnchantments.getLevel(enchHolder);
                        if (ench.equals(this.targetEnchantment) && level == this.targetLevel) { 
                            foundMatchingEnchantment = true; 
                            break; 
                        } 
                    }
                }
            } else {
                // For other items, check regular enchantments
                ItemEnchantments enchantments = resultStack.get(DataComponents.ENCHANTMENTS);
                if (enchantments != null && !enchantments.isEmpty()) {
                    for (Holder<Enchantment> enchHolder : enchantments.keySet()) { 
                        Enchantment ench = enchHolder.value();
                        int level = enchantments.getLevel(enchHolder);
                        if (ench.equals(this.targetEnchantment) && level == this.targetLevel) { 
                            foundMatchingEnchantment = true; 
                            break; 
                        } 
                    }
                }
            }
            
            if (foundMatchingEnchantment) return true; 
        } 
        
        return false;}
    
    private boolean checkTradesForItem(MerchantOffers offers) {
        if (targetItemId == null) return false;
        for (MerchantOffer offer : offers) { 
            ItemStack resultStack = offer.getResult();
            
            // Check if the item ID matches the target
            ResourceLocation itemIdInStack = BuiltInRegistries.ITEM.getKey(resultStack.getItem());
            if (!itemIdInStack.equals(targetItemId)) continue;
            
            if (offer.isOutOfStock()) continue;
            
            ItemStack costA = offer.getCostA();
            ItemStack costB = offer.getCostB();
            
            if (costA.is(Items.EMERALD) && costA.getCount() <= this.maxEmeraldCost) {
                // Allow any item as secondary cost for general items
            } else if (costB.is(Items.EMERALD) && costB.getCount() <= this.maxEmeraldCost) {
                // Allow any item as primary cost for general items
            } else { 
                continue; 
            } 
            
            if (resultStack.getCount() >= this.targetItemCount) return true; 
        } 
        
        return false; 
    }

    private void sendMessageToPlayer(Component message) {
        Minecraft mc = Minecraft.getInstance();
        if (mc != null && mc.player != null) { 
            mc.player.sendSystemMessage(message); 
        }
    }
    
    /**
     * Play the success sound when a target trade is found
     */
    private void playSuccessSound() {
        try { 
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_PLING, 1.0F)); 
            } 
        } catch (Exception e) { 
            EasyAutoCyclerMod.LOGGER.error("Failed to play 'trade found' sound effect", e); 
        }
    }

    private void playStopSound() {
        try {
            Minecraft mc = Minecraft.getInstance();
            if (mc != null && mc.getSoundManager() != null) {
                mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.VILLAGER_NO, 1.0F));
            }
        } catch (Exception e) {
            EasyAutoCyclerMod.LOGGER.error("Failed to play stop sound effect", e);
        }
    }
    
    /**
     * Check trades using the new filter system
     */
    private boolean checkTradesWithFilters(MerchantOffers offers, List<FilterEntry> enabledFilters) {
        if (enabledFilters.isEmpty()) return false;

        this.lastMatchedFilter = null;

        if (isMatchAny(activeProfessionKey)) {
            // OR mode: any filter match is sufficient
            for (FilterEntry filter : enabledFilters) {
                if (checkTradeWithFilter(offers, filter)) {
                    this.lastMatchedFilter = filter;
                    return true;
                }
            }
            return false;
        } else {
            // AND mode: all filters must match
            for (FilterEntry filter : enabledFilters) {
                if (!checkTradeWithFilter(offers, filter)) {
                    return false; // One filter didn't match, fail immediately
                }
            }
            // All filters matched, set the first enabled filter as the match
            this.lastMatchedFilter = enabledFilters.get(0);
            return true;
        }
    }

    /**
     * Check trades against a single filter
     */
    private boolean checkTradeWithFilter(MerchantOffers offers, FilterEntry filter) {
        Item customPaymentItem = null;
        if (!filter.isAnyPaymentItem() && filter.getPaymentItemId() != null) {
            customPaymentItem = BuiltInRegistries.ITEM.getOptional(filter.getPaymentItemId()).orElse(null);
            if (customPaymentItem == null) {
                return false;
            }
        }
        ResourceLocation targetItemId = filter.getItemId();
        ResourceLocation targetEnchId = filter.getEnchantmentId();

        for (MerchantOffer offer : offers) {
            if (offer.isOutOfStock()) continue;

            ItemStack resultStack = offer.getResult();

            // Check price condition first
            ItemStack costA = offer.getCostA();
            ItemStack costB = offer.getCostB();

            boolean priceMatches = false;

            // Determine what payment item we're looking for
            if (filter.isAnyPaymentItem()) {
                if (!costA.isEmpty() && costA.getCount() <= filter.getMaxPrice()) {
                    priceMatches = true;
                }
            } else if (customPaymentItem == null) {
                // Default to emerald payments
                if (costA.is(Items.EMERALD) && costA.getCount() <= filter.getMaxPrice()) {
                    priceMatches = true;
                } else if (costB.is(Items.EMERALD) && costB.getCount() <= filter.getMaxPrice()) {
                    priceMatches = true;
                }
            } else {
                // Custom payment item specified
                if (costA.is(customPaymentItem) && costA.getCount() <= filter.getMaxPrice()) {
                    priceMatches = true;
                } else if (costB.is(customPaymentItem) && costB.getCount() <= filter.getMaxPrice()) {
                    priceMatches = true;
                }
            }

            if (!priceMatches) continue;

            // Check item id condition if specified
            if (targetItemId != null) {
                ResourceLocation itemIdInStack = BuiltInRegistries.ITEM.getKey(resultStack.getItem());
                if (!itemIdInStack.equals(targetItemId)) {
                    continue; // Item doesn't match
                }

                // Check count condition
                if (resultStack.getCount() < filter.getMinCount()) {
                    continue;
                }
            }

            // Check enchantment condition if specified
            if (targetEnchId != null) {
                boolean foundEnchantment = false;

                // Check for stored enchantments (books)
                if (resultStack.is(Items.ENCHANTED_BOOK)) {
                    ItemEnchantments storedEnchantments = resultStack.get(DataComponents.STORED_ENCHANTMENTS);
                    if (storedEnchantments != null && !storedEnchantments.isEmpty()) {
                        for (Holder<Enchantment> enchHolder : storedEnchantments.keySet()) {
                            if (enchHolder.is(targetEnchId) && storedEnchantments.getLevel(enchHolder) >= filter.getEnchantmentLevel()) {
                                foundEnchantment = true;
                                break;
                            }
                        }
                    }
                }

                // Check for regular enchantments (tools, armor, etc.)
                if (!foundEnchantment) {
                    ItemEnchantments enchantments = resultStack.get(DataComponents.ENCHANTMENTS);
                    if (enchantments != null && !enchantments.isEmpty()) {
                        for (Holder<Enchantment> enchHolder : enchantments.keySet()) {
                            if (enchHolder.is(targetEnchId) && enchantments.getLevel(enchHolder) >= filter.getEnchantmentLevel()) {
                                foundEnchantment = true;
                                break;
                            }
                        }
                    }
                }

                if (!foundEnchantment) {
                    continue; // Enchantment condition not met
                }
            }

            // If we get here, all conditions are met
            return true;
        }

        return false;
    }

    /**
     * Load per-profession filter profiles from configuration file
     */
    public void loadFiltersFromConfig() {
        FilterConfig.Config config = FilterConfig.loadFilters();
        this.filtersByProfession.clear();
        this.matchAnyByProfession.clear();
        this.filtersReconciled = false;
        if (config.professionProfiles != null) {
            for (Map.Entry<String, FilterConfig.ProfessionProfile> e : config.professionProfiles.entrySet()) {
                String key = normalizeProfessionKey(e.getKey());
                FilterConfig.ProfessionProfile profile = e.getValue();
                if (profile == null) continue;
                this.filtersByProfession.put(key, FilterConfig.dataToFilters(
                    profile.filters != null ? profile.filters : List.of()));
                this.matchAnyByProfession.put(key, profile.matchAny);
            }
        }
    }
    
    /**
     * Save all per-profession filter profiles to configuration file
     */
    public void saveFiltersToConfig() {
        FilterConfig.saveProfessionProfiles(this.filtersByProfession, this.matchAnyByProfession);
    }
}
