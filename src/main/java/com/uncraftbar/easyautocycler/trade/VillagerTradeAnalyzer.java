package com.uncraftbar.easyautocycler.trade;

import com.uncraftbar.easyautocycler.EasyAutoCyclerMod;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.EnchantmentTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerTrades;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.enchantment.EnchantmentInstance;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.minecraft.world.item.trading.MerchantOffer;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.levelgen.PositionalRandomFactory;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.village.VillagerTradesEvent;
import net.neoforged.neoforge.event.village.WandererTradesEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Field;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Computes all possible trades and exact/probed lowest prices for any villager profession
 * or wandering trader without cycling the villager in-world.
 */
public final class VillagerTradeAnalyzer {
    private record AnalysisCacheKey(
        String professionKey,
        VillagerType villagerType,
        boolean tradeRebalance,
        boolean singleplayer
    ) {}

    private static final Map<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> MULTIPLAYER_CACHE = new HashMap<>();
    @Nullable private static Int2ObjectMap<VillagerTrades.ItemListing[]> MULTIPLAYER_WANDERER_CACHE = null;
    private static final Map<AnalysisCacheKey, List<PossibleTradeEntry>> ANALYSIS_CACHE = new HashMap<>();
    private static final Map<String, Optional<Field>> INT_FIELD_CACHE = new HashMap<>();
    private static final Map<String, Optional<Field>> TYPE_FIELD_CACHE = new HashMap<>();
    private static final BoundaryRandomSource MIN_BOUNDARY_RNG = new BoundaryRandomSource(false);
    private static final BoundaryRandomSource MAX_BOUNDARY_RNG = new BoundaryRandomSource(true);

    private VillagerTradeAnalyzer() {}

    public static void clearCache() {
        MULTIPLAYER_CACHE.clear();
        MULTIPLAYER_WANDERER_CACHE = null;
        ANALYSIS_CACHE.clear();
    }

    public static List<VillagerProfession> getAvailableProfessions() {
        List<VillagerProfession> list = new ArrayList<>();
        for (VillagerProfession prof : BuiltInRegistries.VILLAGER_PROFESSION) {
            if (prof == VillagerProfession.NONE || prof == VillagerProfession.NITWIT) continue;
            list.add(prof);
        }
        list.sort(Comparator.comparing(p -> VillagerContextTracker.formatProfessionName(p, false)));
        return list;
    }

    public static List<PossibleTradeEntry> analyzeProfession(
        VillagerProfession profession,
        VillagerType villagerType,
        @Nullable Level level
    ) {
        if (level == null || profession == null || profession == VillagerProfession.NONE || profession == VillagerProfession.NITWIT) {
            return List.of();
        }

        VillagerType safeType = villagerType != null ? villagerType : VillagerType.PLAINS;
        boolean tradeRebalance = level.enabledFeatures().contains(FeatureFlags.TRADE_REBALANCE);
        boolean singleplayer = Minecraft.getInstance().getSingleplayerServer() != null;
        AnalysisCacheKey cacheKey = new AnalysisCacheKey(
            VillagerContextTracker.professionKey(profession, false),
            safeType,
            tradeRebalance,
            singleplayer
        );
        List<PossibleTradeEntry> cached = ANALYSIS_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        Int2ObjectMap<VillagerTrades.ItemListing[]> tradeMap = getTradesForProfession(profession, level);
        if (tradeMap == null || tradeMap.isEmpty()) {
            ANALYSIS_CACHE.put(cacheKey, List.of());
            return List.of();
        }

        Villager dummy = new Villager(EntityType.VILLAGER, level, safeType);
        Map<String, PossibleTradeEntry> aggregated = new LinkedHashMap<>();

        for (int tier = 1; tier <= 5; tier++) {
            VillagerTrades.ItemListing[] listings = tradeMap.get(tier);
            if (listings == null || listings.length == 0) continue;

            dummy.setVillagerData(new VillagerData(safeType, profession, tier));
            for (VillagerTrades.ItemListing listing : listings) {
                if (listing == null) continue;
                analyzeListing(listing, tier, dummy, level, aggregated);
            }
        }

        List<PossibleTradeEntry> result = Collections.unmodifiableList(new ArrayList<>(aggregated.values()));
        ANALYSIS_CACHE.put(cacheKey, result);
        return result;
    }

    public static List<PossibleTradeEntry> analyzeWanderingTrader(@Nullable Level level) {
        if (level == null) return List.of();

        boolean tradeRebalance = level.enabledFeatures().contains(FeatureFlags.TRADE_REBALANCE);
        boolean singleplayer = Minecraft.getInstance().getSingleplayerServer() != null;
        AnalysisCacheKey cacheKey = new AnalysisCacheKey(
            "minecraft:wandering_trader",
            VillagerType.PLAINS,
            tradeRebalance,
            singleplayer
        );
        List<PossibleTradeEntry> cached = ANALYSIS_CACHE.get(cacheKey);
        if (cached != null) {
            return cached;
        }

        Int2ObjectMap<VillagerTrades.ItemListing[]> tradeMap = getWandererTrades(level);
        if (tradeMap == null || tradeMap.isEmpty()) {
            ANALYSIS_CACHE.put(cacheKey, List.of());
            return List.of();
        }

        Villager dummy = new Villager(EntityType.VILLAGER, level, VillagerType.PLAINS);
        Map<String, PossibleTradeEntry> aggregated = new LinkedHashMap<>();

        for (int tier = 1; tier <= 2; tier++) {
            VillagerTrades.ItemListing[] listings = tradeMap.get(tier);
            if (listings == null || listings.length == 0) continue;
            for (VillagerTrades.ItemListing listing : listings) {
                if (listing == null) continue;
                analyzeListing(listing, tier, dummy, level, aggregated);
            }
        }

        List<PossibleTradeEntry> result = Collections.unmodifiableList(new ArrayList<>(aggregated.values()));
        ANALYSIS_CACHE.put(cacheKey, result);
        return result;
    }

    @Nullable
    private static Int2ObjectMap<VillagerTrades.ItemListing[]> getTradesForProfession(VillagerProfession profession, Level level) {
        if (level.enabledFeatures().contains(FeatureFlags.TRADE_REBALANCE)
                && VillagerTrades.EXPERIMENTAL_TRADES.containsKey(profession)) {
            return VillagerTrades.EXPERIMENTAL_TRADES.get(profession);
        }

        if (Minecraft.getInstance().getSingleplayerServer() != null) {
            return VillagerTrades.TRADES.get(profession);
        }

        if (MULTIPLAYER_CACHE.containsKey(profession)) {
            return MULTIPLAYER_CACHE.get(profession);
        }

        Int2ObjectMap<VillagerTrades.ItemListing[]> base = VillagerTrades.TRADES.get(profession);
        Int2ObjectMap<List<VillagerTrades.ItemListing>> mutable = new Int2ObjectOpenHashMap<>();
        for (int tier = 1; tier <= 5; tier++) {
            List<VillagerTrades.ItemListing> list = new ArrayList<>();
            if (base != null && base.get(tier) != null) {
                for (VillagerTrades.ItemListing item : base.get(tier)) {
                    list.add(item);
                }
            }
            mutable.put(tier, list);
        }

        try {
            VillagerTradesEvent event = new VillagerTradesEvent(mutable, profession, level.registryAccess());
            NeoForge.EVENT_BUS.post(event);
        } catch (Throwable t) {
            EasyAutoCyclerMod.LOGGER.debug("VillagerTradesEvent probe failed for {}", profession, t);
        }

        Int2ObjectMap<VillagerTrades.ItemListing[]> result = new Int2ObjectOpenHashMap<>();
        for (int tier = 1; tier <= 5; tier++) {
            List<VillagerTrades.ItemListing> list = mutable.get(tier);
            if (list != null && !list.isEmpty()) {
                result.put(tier, list.toArray(VillagerTrades.ItemListing[]::new));
            }
        }
        MULTIPLAYER_CACHE.put(profession, result);
        return result;
    }

    private static Int2ObjectMap<VillagerTrades.ItemListing[]> getWandererTrades(Level level) {
        if (Minecraft.getInstance().getSingleplayerServer() != null) {
            return VillagerTrades.WANDERING_TRADER_TRADES;
        }
        if (MULTIPLAYER_WANDERER_CACHE != null) {
            return MULTIPLAYER_WANDERER_CACHE;
        }

        List<VillagerTrades.ItemListing> generic = new ArrayList<>();
        List<VillagerTrades.ItemListing> rare = new ArrayList<>();
        VillagerTrades.ItemListing[] base1 = VillagerTrades.WANDERING_TRADER_TRADES.get(1);
        VillagerTrades.ItemListing[] base2 = VillagerTrades.WANDERING_TRADER_TRADES.get(2);
        if (base1 != null) {
            for (VillagerTrades.ItemListing l : base1) generic.add(l);
        }
        if (base2 != null) {
            for (VillagerTrades.ItemListing l : base2) rare.add(l);
        }

        try {
            WandererTradesEvent event = new WandererTradesEvent(generic, rare, level.registryAccess());
            NeoForge.EVENT_BUS.post(event);
        } catch (Throwable t) {
            EasyAutoCyclerMod.LOGGER.debug("WandererTradesEvent probe failed", t);
        }

        Int2ObjectMap<VillagerTrades.ItemListing[]> result = new Int2ObjectOpenHashMap<>();
        if (!generic.isEmpty()) result.put(1, generic.toArray(VillagerTrades.ItemListing[]::new));
        if (!rare.isEmpty()) result.put(2, rare.toArray(VillagerTrades.ItemListing[]::new));
        MULTIPLAYER_WANDERER_CACHE = result;
        return result;
    }

    private static void analyzeListing(
        VillagerTrades.ItemListing listing,
        int tier,
        Villager dummy,
        Level level,
        Map<String, PossibleTradeEntry> out
    ) {
        VillagerTrades.ItemListing target = unwrapListing(listing);
        if (isListingOfClass(target.getClass(), "EnchantBookForEmeralds")) {
            analyzeEnchantBookListing(target, tier, level, out);
            return;
        }
        if (isListingOfClass(target.getClass(), "EnchantedItemForEmeralds")) {
            analyzeEnchantedItemListing(target, tier, level, out);
            return;
        }
        if (isListingOfClass(target.getClass(), "TreasureMapForEmeralds")) {
            analyzeTreasureMapListing(target, tier, out);
            return;
        }
        String className = target.getClass().getName();
        if (className.endsWith("EmeraldForItems")
                || className.endsWith("ItemsForEmeralds")
                || className.endsWith("ItemsAndEmeraldsToItems")
                || className.endsWith("EmeraldsForVillagerTypeItem")
                || className.endsWith("SuspiciousStewForEmerald")) {
            probeOffer(target, tier, dummy, MIN_BOUNDARY_RNG, out);
            return;
        }

        // General probe into per-listing map so random enchanted book generators can be recognized & expanded
        Map<String, PossibleTradeEntry> listingOut = new LinkedHashMap<>();
        probeOffer(target, tier, dummy, MIN_BOUNDARY_RNG, listingOut);
        probeOffer(target, tier, dummy, MAX_BOUNDARY_RNG, listingOut);
        RandomSource seededRng = RandomSource.create(0L);
        for (int seed = 1; seed <= 64; seed++) {
            seededRng.setSeed(seed * 7919L + tier * 31L);
            probeOffer(target, tier, dummy, seededRng, listingOut);
        }

        expandIfRandomBookGenerator(target, tier, level, listingOut);
        for (Map.Entry<String, PossibleTradeEntry> e : listingOut.entrySet()) {
            mergeOrInsert(out, e.getKey(), e.getValue());
        }
    }

    private static void expandIfRandomBookGenerator(
        VillagerTrades.ItemListing listing,
        int tier,
        Level level,
        Map<String, PossibleTradeEntry> listingOut
    ) {
        if (listingOut.size() < 2) return;
        ResourceLocation bookId = BuiltInRegistries.ITEM.getKey(Items.ENCHANTED_BOOK);
        ResourceLocation emeraldId = BuiltInRegistries.ITEM.getKey(Items.EMERALD);

        var registry = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        int tradeableHits = 0;
        Set<ResourceLocation> distinctEnchants = new HashSet<>();
        List<PossibleTradeEntry> rolledBooks = new ArrayList<>();

        for (PossibleTradeEntry entry : listingOut.values()) {
            if (!bookId.equals(entry.getResultItemId()) || !emeraldId.equals(entry.getCostAItemId())) continue;
            if (entry.getEnchantmentId() != null) {
                distinctEnchants.add(entry.getEnchantmentId());
                rolledBooks.add(entry);
                Optional<Holder.Reference<Enchantment>> h = registry.getHolder(entry.getEnchantmentId());
                if (h.isPresent() && h.get().is(EnchantmentTags.TRADEABLE)) {
                    tradeableHits++;
                }
            }
        }
        if (distinctEnchants.size() < 2) return;

        // Expand analytical bounds for any rolled book entries so none stay stuck as "Fixed"
        for (PossibleTradeEntry entry : rolledBooks) {
            Optional<Holder.Reference<Enchantment>> h = registry.getHolder(entry.getEnchantmentId());
            if (h.isEmpty()) continue;
            int lvl = Math.max(1, entry.getEnchantmentLevel());
            boolean doublePrice = h.get().is(EnchantmentTags.DOUBLE_TRADE_PRICE);
            int minCost = 2 + 3 * lvl;
            int maxCost = 2 + (5 + lvl * 10 - 1) + 3 * lvl;
            if (doublePrice) {
                minCost *= 2;
                maxCost *= 2;
            }
            minCost = Math.min(64, Math.max(1, minCost));
            maxCost = Math.min(64, Math.max(minCost, maxCost));
            entry.mergeCosts(minCost, maxCost, entry.getMinCostB(), entry.getMaxCostB(), 1, 1);
        }

        if (tradeableHits >= 2) {
            analyzeEnchantBookListing(listing, tier, level, listingOut);
        }
    }

    private static VillagerTrades.ItemListing unwrapListing(VillagerTrades.ItemListing listing) {
        VillagerTrades.ItemListing current = listing;
        Set<Object> visited = new HashSet<>();
        for (int depth = 0; depth < 4 && visited.add(current); depth++) {
            VillagerTrades.ItemListing inner = null;
            for (Class<?> c = current.getClass(); c != null && c != Object.class; c = c.getSuperclass()) {
                for (Field f : c.getDeclaredFields()) {
                    try {
                        f.setAccessible(true);
                        Object val = f.get(current);
                        if (val instanceof VillagerTrades.ItemListing wrapped && !visited.contains(wrapped)) {
                            inner = wrapped;
                            break;
                        }
                    } catch (Throwable ignored) {}
                }
                if (inner != null) break;
            }
            if (inner == null) break;
            current = inner;
        }
        return current;
    }

    @SuppressWarnings("unchecked")
    private static void analyzeEnchantBookListing(
        VillagerTrades.ItemListing listing,
        int tier,
        Level level,
        Map<String, PossibleTradeEntry> out
    ) {
        try {
            int minLevel = getIntField(listing, "minLevel", 1);
            int maxLevel = getIntField(listing, "maxLevel", Integer.MAX_VALUE);
            TagKey<Enchantment> tag = getFieldByType(listing, TagKey.class, EnchantmentTags.TRADEABLE);

            var registry = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
            Optional<HolderSet.Named<Enchantment>> namedOpt = registry.getTag(tag);
            if (namedOpt.isEmpty() && !EnchantmentTags.TRADEABLE.equals(tag)) {
                namedOpt = registry.getTag(EnchantmentTags.TRADEABLE);
            }
            if (namedOpt.isEmpty()) return;

            ResourceLocation bookId = BuiltInRegistries.ITEM.getKey(Items.ENCHANTED_BOOK);
            ResourceLocation emeraldId = BuiltInRegistries.ITEM.getKey(Items.EMERALD);

            for (Holder<Enchantment> holder : namedOpt.get()) {
                Enchantment ench = holder.value();
                ResourceLocation enchId = holder.unwrapKey().map(ResourceKey::location).orElse(null);
                if (enchId == null) continue;

                int low = Math.max(ench.getMinLevel(), minLevel);
                int high = Math.min(ench.getMaxLevel(), maxLevel);
                boolean doublePrice = holder.is(EnchantmentTags.DOUBLE_TRADE_PRICE);
                EnumSet<GearCategory> gear = GearCategory.classifyEnchantment(ench);
                int gearOrder = GearCategory.primarySortOrder(gear, true);

                for (int lvl = low; lvl <= high; lvl++) {
                    // Vanilla EnchantBookForEmeralds: j = 2 + random.nextInt(5 + l * 10) + 3 * l
                    int minCost = 2 + 3 * lvl;
                    int maxCost = 2 + (5 + lvl * 10 - 1) + 3 * lvl;
                    if (doublePrice) {
                        minCost *= 2;
                        maxCost *= 2;
                    }
                    minCost = Math.min(64, Math.max(1, minCost));
                    maxCost = Math.min(64, Math.max(minCost, maxCost));

                    ItemStack book = new ItemStack(Items.ENCHANTED_BOOK);
                    ItemEnchantments.Mutable mut = new ItemEnchantments.Mutable(ItemEnchantments.EMPTY);
                    mut.set(holder, lvl);
                    book.set(DataComponents.STORED_ENCHANTMENTS, mut.toImmutable());

                    String name = Enchantment.getFullname(holder, lvl).getString();
                    ResourceLocation plainBookId = BuiltInRegistries.ITEM.getKey(Items.BOOK);
                    String key = tier + "|" + bookId + "|" + enchId + ":" + lvl + ",|" + emeraldId + "|" + plainBookId;
                    mergeOrInsert(
                        out,
                        key,
                        new PossibleTradeEntry(
                            tier,
                            book,
                            bookId,
                            1,
                            1,
                            enchId,
                            lvl,
                            high,
                            false,
                            List.of(),
                            new ItemStack(Items.EMERALD, minCost),
                            emeraldId,
                            minCost,
                            maxCost,
                            new ItemStack(Items.BOOK),
                            BuiltInRegistries.ITEM.getKey(Items.BOOK),
                            1,
                            1,
                            name,
                            gear,
                            gearOrder
                        )
                    );
                }
            }
        } catch (Throwable t) {
            EasyAutoCyclerMod.LOGGER.debug("Failed analytical EnchantBookForEmeralds inspection", t);
        }
    }

    private static void analyzeEnchantedItemListing(
        VillagerTrades.ItemListing listing,
        int tier,
        Level level,
        Map<String, PossibleTradeEntry> out
    ) {
        try {
            ItemStack itemStack = getFieldByType(listing, ItemStack.class, ItemStack.EMPTY);
            int baseCost = getIntField(listing, "baseEmeraldCost", 1);
            if (itemStack.isEmpty()) return;

            int minCost = Math.max(1, Math.min(64, baseCost + 5));
            int maxCost = Math.max(minCost, Math.min(64, baseCost + 19));
            ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(itemStack.getItem());
            ResourceLocation emeraldId = BuiltInRegistries.ITEM.getKey(Items.EMERALD);

            ItemStack displayStack = itemStack.copy();
            List<PossibleTradeEntry.RandomEnchantOption> randomEnchants = computePossibleRandomEnchants(displayStack, baseCost, level);
            String name = randomEnchants.isEmpty()
                ? displayStack.getHoverName().getString() + " (Random Enchant)"
                : displayStack.getHoverName().getString() + " (" + randomEnchants.size() + " possible enchants)";
            String key = tier + "|" + itemId + "|random_enchant|" + emeraldId;
            EnumSet<GearCategory> gear = GearCategory.classifyItem(displayStack, itemId);
            int gearOrder = GearCategory.primarySortOrder(gear, false);

            mergeOrInsert(
                out,
                key,
                new PossibleTradeEntry(
                    tier,
                    displayStack,
                    itemId,
                    displayStack.getCount(),
                    displayStack.getCount(),
                    null,
                    1,
                    1,
                    true,
                    randomEnchants,
                    new ItemStack(Items.EMERALD, minCost),
                    emeraldId,
                    minCost,
                    maxCost,
                    ItemStack.EMPTY,
                    null,
                    0,
                    0,
                    name,
                    gear,
                    gearOrder
                )
            );
        } catch (Throwable t) {
            EasyAutoCyclerMod.LOGGER.debug("Failed analytical EnchantedItemForEmeralds inspection", t);
        }
    }

    private static List<PossibleTradeEntry.RandomEnchantOption> computePossibleRandomEnchants(
        ItemStack stack,
        int baseCost,
        Level level
    ) {
        int enchantability = Math.max(0, stack.getEnchantmentValue());
        if (enchantability <= 0) return List.of();

        var registry = level.registryAccess().registryOrThrow(Registries.ENCHANTMENT);
        Optional<HolderSet.Named<Enchantment>> tagOpt = registry.getTag(EnchantmentTags.ON_TRADED_EQUIPMENT);
        List<Holder<Enchantment>> pool = new ArrayList<>();
        if (tagOpt.isPresent()) {
            for (Holder<Enchantment> h : tagOpt.get()) {
                pool.add(h);
            }
        } else {
            registry.holders().forEach(pool::add);
        }
        if (pool.isEmpty()) return List.of();

        Map<ResourceLocation, int[]> bounds = new LinkedHashMap<>(); // [minLvl, maxLvl, minEmerald]
        Map<ResourceLocation, String> names = new HashMap<>();

        int globalMinMod = Math.max(1, Math.round(6 * 0.85f));
        int globalMaxMod = Math.max(globalMinMod, Math.round((20 + 2 * (enchantability / 4)) * 1.15f));
        @SuppressWarnings("unchecked")
        List<EnchantmentInstance>[] precomputedByModLevel = new List[globalMaxMod - globalMinMod + 1];
        for (int modLevel = globalMinMod; modLevel <= globalMaxMod; modLevel++) {
            precomputedByModLevel[modLevel - globalMinMod] =
                EnchantmentHelper.getAvailableEnchantmentResults(modLevel, stack, pool.stream());
        }

        for (int i = 5; i <= 19; i++) {
            int emeraldCost = Math.max(1, Math.min(64, baseCost + i));
            int lowMod = Math.max(globalMinMod, Math.round((i + 1) * 0.85f));
            int highMod = Math.min(globalMaxMod, Math.max(lowMod, Math.round((i + 1 + 2 * (enchantability / 4)) * 1.15f)));

            for (int modLevel = lowMod; modLevel <= highMod; modLevel++) {
                List<EnchantmentInstance> available = precomputedByModLevel[modLevel - globalMinMod];
                for (EnchantmentInstance inst : available) {
                    ResourceLocation id = inst.enchantment.unwrapKey().map(ResourceKey::location).orElse(null);
                    if (id == null) continue;
                    names.putIfAbsent(id, inst.enchantment.value().description().getString());
                    int[] arr = bounds.get(id);
                    if (arr == null) {
                        bounds.put(id, new int[] { inst.level, inst.level, emeraldCost });
                    } else {
                        arr[0] = Math.min(arr[0], inst.level);
                        arr[1] = Math.max(arr[1], inst.level);
                        arr[2] = Math.min(arr[2], emeraldCost);
                    }
                }
            }
        }

        List<PossibleTradeEntry.RandomEnchantOption> result = new ArrayList<>(bounds.size());
        for (Map.Entry<ResourceLocation, int[]> e : bounds.entrySet()) {
            int[] arr = e.getValue();
            result.add(new PossibleTradeEntry.RandomEnchantOption(
                e.getKey(),
                names.getOrDefault(e.getKey(), e.getKey().getPath()),
                arr[0],
                arr[1],
                arr[2]
            ));
        }
        result.sort(Comparator.comparing(PossibleTradeEntry.RandomEnchantOption::displayName, String.CASE_INSENSITIVE_ORDER));
        return result;
    }

    public record PriceCheckResult(
        boolean tradeOffered,
        boolean enchantLevelAchievable,
        int minPossiblePrice,
        int maxPossiblePrice,
        int maxAchievableEnchantLevel,
        String paymentUnit
    ) {}

    public static boolean professionSupportsEnchantments(List<PossibleTradeEntry> professionTrades) {
        if (professionTrades == null) return false;
        for (PossibleTradeEntry entry : professionTrades) {
            if (entry.getEnchantmentId() != null || entry.hasPossibleRandomEnchants()) {
                return true;
            }
        }
        return false;
    }

    public static PriceCheckResult checkFilterPrice(
        List<PossibleTradeEntry> professionTrades,
        @Nullable ResourceLocation itemId,
        @Nullable ResourceLocation enchantmentId,
        int minEnchLevel,
        @Nullable ResourceLocation paymentItemId,
        boolean anyPaymentItem
    ) {
        ResourceLocation emeraldId = BuiltInRegistries.ITEM.getKey(Items.EMERALD);
        String paymentUnit = anyPaymentItem
            ? "items"
            : (paymentItemId == null ? "emeralds" : paymentItemId.getPath());
        if (professionTrades == null || professionTrades.isEmpty()) {
            return new PriceCheckResult(false, false, 0, 0, 0, paymentUnit);
        }

        boolean tradeOffered = false;
        boolean enchantLevelAchievable = false;
        int minPossible = Integer.MAX_VALUE;
        int maxPossible = 0;
        int maxAchievableEnchLvl = 0;

        for (PossibleTradeEntry entry : professionTrades) {
            if (itemId != null && !entry.getResultItemId().equals(itemId)) {
                continue;
            }

            int entryMinPrice;
            int entryMaxPrice;
            if (anyPaymentItem) {
                entryMinPrice = entry.getMinCostA();
                entryMaxPrice = entry.getMaxCostA();
            } else {
                ResourceLocation targetPay = paymentItemId != null ? paymentItemId : emeraldId;
                if (entry.getCostAItemId().equals(targetPay)) {
                    entryMinPrice = entry.getMinCostA();
                    entryMaxPrice = entry.getMaxCostA();
                } else if (entry.getCostBItemId() != null && entry.getCostBItemId().equals(targetPay)) {
                    entryMinPrice = entry.getMinCostB();
                    entryMaxPrice = entry.getMaxCostB();
                } else {
                    continue;
                }
            }

            if (enchantmentId == null) {
                tradeOffered = true;
                enchantLevelAchievable = true;
                minPossible = Math.min(minPossible, entryMinPrice);
                maxPossible = Math.max(maxPossible, entryMaxPrice);
            } else if (entry.getEnchantmentId() != null && entry.getEnchantmentId().equals(enchantmentId)) {
                tradeOffered = true;
                maxAchievableEnchLvl = Math.max(maxAchievableEnchLvl, entry.getEnchantmentLevel());
                if (entry.getEnchantmentLevel() >= minEnchLevel) {
                    enchantLevelAchievable = true;
                    minPossible = Math.min(minPossible, entryMinPrice);
                    maxPossible = Math.max(maxPossible, entryMaxPrice);
                }
            } else if (entry.hasPossibleRandomEnchants()) {
                for (PossibleTradeEntry.RandomEnchantOption opt : entry.getPossibleRandomEnchants()) {
                    if (opt.id().equals(enchantmentId)) {
                        tradeOffered = true;
                        maxAchievableEnchLvl = Math.max(maxAchievableEnchLvl, opt.maxLevel());
                        if (opt.maxLevel() >= minEnchLevel) {
                            enchantLevelAchievable = true;
                            int optMin = (!anyPaymentItem && paymentItemId == null && entry.isEmeraldCost())
                                ? opt.minEmeraldCost()
                                : entryMinPrice;
                            minPossible = Math.min(minPossible, optMin);
                            maxPossible = Math.max(maxPossible, entryMaxPrice);
                        }
                    }
                }
            }
        }

        if (!tradeOffered || !enchantLevelAchievable || minPossible == Integer.MAX_VALUE) {
            return new PriceCheckResult(tradeOffered, enchantLevelAchievable, 0, 0, maxAchievableEnchLvl, paymentUnit);
        }
        return new PriceCheckResult(true, true, minPossible, maxPossible, maxAchievableEnchLvl, paymentUnit);
    }

    private static void analyzeTreasureMapListing(
        VillagerTrades.ItemListing listing,
        int tier,
        Map<String, PossibleTradeEntry> out
    ) {
        try {
            int emeraldCost = getIntField(listing, "emeraldCost", 13);
            String displayKey = getFieldByType(listing, String.class, "filled_map.explorer");
            String name = Component.translatable(displayKey).getString();

            ResourceLocation mapId = BuiltInRegistries.ITEM.getKey(Items.FILLED_MAP);
            ResourceLocation emeraldId = BuiltInRegistries.ITEM.getKey(Items.EMERALD);
            ResourceLocation compassId = BuiltInRegistries.ITEM.getKey(Items.COMPASS);

            ItemStack mapStack = new ItemStack(Items.FILLED_MAP);
            String key = tier + "|" + mapId + "|" + displayKey + "|" + emeraldId + "|" + compassId;

            mergeOrInsert(
                out,
                key,
                new PossibleTradeEntry(
                    tier,
                    mapStack,
                    mapId,
                    1,
                    1,
                    null,
                    1,
                    1,
                    false,
                    new ItemStack(Items.EMERALD, emeraldCost),
                    emeraldId,
                    emeraldCost,
                    emeraldCost,
                    new ItemStack(Items.COMPASS),
                    compassId,
                    1,
                    1,
                    name
                )
            );
        } catch (Throwable t) {
            EasyAutoCyclerMod.LOGGER.debug("Failed analytical TreasureMapForEmeralds inspection", t);
        }
    }

    private static void probeOffer(
        VillagerTrades.ItemListing listing,
        int tier,
        Villager dummy,
        RandomSource rng,
        Map<String, PossibleTradeEntry> out
    ) {
        MerchantOffer offer;
        try {
            offer = listing.getOffer(dummy, rng);
        } catch (Throwable ignored) {
            return;
        }
        if (offer == null) return;

        ItemStack result = offer.getResult();
        if (result.isEmpty()) return;

        ItemStack costA = offer.getBaseCostA();
        if (costA.isEmpty()) return;
        ItemStack costB = offer.getCostB();

        ResourceLocation resultId = BuiltInRegistries.ITEM.getKey(result.getItem());
        ResourceLocation costAId = BuiltInRegistries.ITEM.getKey(costA.getItem());
        ResourceLocation costBId = costB.isEmpty() ? null : BuiltInRegistries.ITEM.getKey(costB.getItem());

        ResourceLocation enchId = null;
        int enchLvl = 1;
        int enchMaxLvl = 1;
        List<String> variantParts = new ArrayList<>();
        List<String> enchNames = new ArrayList<>();

        ItemEnchantments stored = result.get(DataComponents.STORED_ENCHANTMENTS);
        if (stored != null && !stored.isEmpty()) {
            for (Holder<Enchantment> h : stored.keySet()) {
                ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElse(null);
                int lvl = stored.getLevel(h);
                if (enchId == null) {
                    enchId = id;
                    enchLvl = lvl;
                    enchMaxLvl = Math.max(1, h.value().getMaxLevel());
                }
                variantParts.add(id + ":" + lvl);
                enchNames.add(Enchantment.getFullname(h, lvl).getString());
            }
        }
        ItemEnchantments directEnch = result.get(DataComponents.ENCHANTMENTS);
        if (directEnch != null && !directEnch.isEmpty()) {
            for (Holder<Enchantment> h : directEnch.keySet()) {
                ResourceLocation id = h.unwrapKey().map(ResourceKey::location).orElse(null);
                int lvl = directEnch.getLevel(h);
                if (enchId == null) {
                    enchId = id;
                    enchLvl = lvl;
                    enchMaxLvl = Math.max(1, h.value().getMaxLevel());
                }
                variantParts.add(id + ":" + lvl);
                if (stored == null || stored.isEmpty()) {
                    enchNames.add(Enchantment.getFullname(h, lvl).getString());
                }
            }
        }

        if (result.is(Items.ENCHANTED_BOOK) && (stored == null || stored.isEmpty())
                && directEnch != null && !directEnch.isEmpty()) {
            result = result.copy();
            result.set(DataComponents.STORED_ENCHANTMENTS, directEnch);
        }

        Collections.sort(variantParts);
        StringBuilder variantKey = new StringBuilder();
        for (String part : variantParts) {
            variantKey.append(part).append(',');
        }

        PotionContents potion = result.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.potion().isPresent()) {
            variantKey.append("pot=").append(potion.potion().get().unwrapKey().map(ResourceKey::location).orElse(null));
        }

        String displayName = result.getHoverName().getString();
        if (result.is(Items.ENCHANTED_BOOK)) {
            if (!enchNames.isEmpty()) {
                displayName = String.join(", ", enchNames);
            } else if (displayName.equals(new ItemStack(Items.ENCHANTED_BOOK).getHoverName().getString())) {
                displayName = "Enchanted Book (Random)";
            }
        }
        String key = tier + "|" + resultId + "|" + variantKey + "|" + costAId + "|" + costBId;
        EnumSet<GearCategory> gear;
        int gearOrder;
        if (result.is(Items.ENCHANTED_BOOK)) {
            gear = EnumSet.noneOf(GearCategory.class);
            ItemEnchantments bookEnchs = (stored != null && !stored.isEmpty()) ? stored : directEnch;
            if (bookEnchs != null && !bookEnchs.isEmpty()) {
                for (Holder<Enchantment> h : bookEnchs.keySet()) {
                    gear.addAll(GearCategory.classifyEnchantment(h.value()));
                }
            }
            gearOrder = GearCategory.primarySortOrder(gear, true);
        } else {
            gear = GearCategory.classifyItem(result, resultId);
            gearOrder = GearCategory.primarySortOrder(gear, false);
        }

        mergeOrInsert(
            out,
            key,
            new PossibleTradeEntry(
                tier,
                result,
                resultId,
                result.getCount(),
                result.getCount(),
                enchId,
                enchLvl,
                enchMaxLvl,
                false,
                List.of(),
                costA,
                costAId,
                costA.getCount(),
                costA.getCount(),
                costB,
                costBId,
                costB.isEmpty() ? 0 : costB.getCount(),
                costB.isEmpty() ? 0 : costB.getCount(),
                displayName,
                gear,
                gearOrder
            )
        );
    }

    private static void mergeOrInsert(Map<String, PossibleTradeEntry> map, String key, PossibleTradeEntry entry) {
        PossibleTradeEntry existing = map.get(key);
        if (existing == null) {
            map.put(key, entry);
        } else {
            existing.mergeCosts(
                entry.getMinCostA(),
                entry.getMaxCostA(),
                entry.getMinCostB(),
                entry.getMaxCostB(),
                entry.getMinResultCount(),
                entry.getMaxResultCount()
            );
        }
    }

    private static boolean isListingOfClass(Class<?> cls, String suffix) {
        for (Class<?> c = cls; c != null && c != Object.class; c = c.getSuperclass()) {
            if (c.getName().endsWith(suffix)) {
                return true;
            }
        }
        return false;
    }

    private static int getIntField(Object target, String preferredName, int fallback) {
        try {
            String cacheKey = target.getClass().getName() + "#" + preferredName;
            Optional<Field> fieldOpt = INT_FIELD_CACHE.computeIfAbsent(cacheKey, k -> {
                try {
                    Field f = target.getClass().getDeclaredField(preferredName);
                    f.setAccessible(true);
                    return Optional.of(f);
                } catch (Throwable ignored) {
                    return Optional.empty();
                }
            });
            return fieldOpt.isPresent() ? fieldOpt.get().getInt(target) : fallback;
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getFieldByType(Object target, Class<T> type, T fallback) {
        String cacheKey = target.getClass().getName() + "#" + type.getName();
        Optional<Field> fieldOpt = TYPE_FIELD_CACHE.computeIfAbsent(cacheKey, k -> {
            for (Field f : target.getClass().getDeclaredFields()) {
                if (type.isAssignableFrom(f.getType())) {
                    try {
                        f.setAccessible(true);
                        return Optional.of(f);
                    } catch (Throwable ignored) {}
                }
            }
            return Optional.empty();
        });
        if (fieldOpt.isPresent()) {
            try {
                Object val = fieldOpt.get().get(target);
                if (val != null) {
                    return (T) val;
                }
            } catch (Throwable ignored) {}
        }
        return fallback;
    }

    /**
     * Deterministic RandomSource returning exact lower or upper bounds for probing trade ranges.
     */
    private static final class BoundaryRandomSource implements RandomSource {
        private final boolean upperBound;

        private BoundaryRandomSource(boolean upperBound) {
            this.upperBound = upperBound;
        }

        @Override
        public RandomSource fork() {
            return this;
        }

        @Override
        public PositionalRandomFactory forkPositional() {
            return RandomSource.create(upperBound ? 987654321L : 0L).forkPositional();
        }

        @Override
        public void setSeed(long seed) {}

        @Override
        public int nextInt() {
            return upperBound ? Integer.MAX_VALUE : 0;
        }

        @Override
        public int nextInt(int bound) {
            if (bound <= 0) return 0;
            return upperBound ? bound - 1 : 0;
        }

        @Override
        public long nextLong() {
            return upperBound ? Long.MAX_VALUE : 0L;
        }

        @Override
        public boolean nextBoolean() {
            return upperBound;
        }

        @Override
        public float nextFloat() {
            return upperBound ? 0.999999f : 0.0f;
        }

        @Override
        public double nextDouble() {
            return upperBound ? 0.999999d : 0.0d;
        }

        @Override
        public double nextGaussian() {
            return 0.0d;
        }
    }
}
