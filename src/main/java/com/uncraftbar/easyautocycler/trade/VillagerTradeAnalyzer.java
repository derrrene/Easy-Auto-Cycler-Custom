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
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Computes all possible trades and exact/probed lowest prices for any villager profession
 * or wandering trader without cycling the villager in-world.
 */
public final class VillagerTradeAnalyzer {
    private static final Map<VillagerProfession, Int2ObjectMap<VillagerTrades.ItemListing[]>> MULTIPLAYER_CACHE = new HashMap<>();
    @Nullable private static Int2ObjectMap<VillagerTrades.ItemListing[]> MULTIPLAYER_WANDERER_CACHE = null;

    private VillagerTradeAnalyzer() {}

    public static void clearCache() {
        MULTIPLAYER_CACHE.clear();
        MULTIPLAYER_WANDERER_CACHE = null;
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

        Int2ObjectMap<VillagerTrades.ItemListing[]> tradeMap = getTradesForProfession(profession, level);
        if (tradeMap == null || tradeMap.isEmpty()) {
            return List.of();
        }

        Villager dummy = new Villager(EntityType.VILLAGER, level, villagerType);
        Map<String, PossibleTradeEntry> aggregated = new LinkedHashMap<>();

        for (int tier = 1; tier <= 5; tier++) {
            VillagerTrades.ItemListing[] listings = tradeMap.get(tier);
            if (listings == null || listings.length == 0) continue;

            dummy.setVillagerData(new VillagerData(villagerType, profession, tier));
            for (VillagerTrades.ItemListing listing : listings) {
                if (listing == null) continue;
                analyzeListing(listing, tier, dummy, level, aggregated);
            }
        }

        return new ArrayList<>(aggregated.values());
    }

    public static List<PossibleTradeEntry> analyzeWanderingTrader(@Nullable Level level) {
        if (level == null) return List.of();

        Int2ObjectMap<VillagerTrades.ItemListing[]> tradeMap = getWandererTrades(level);
        if (tradeMap == null || tradeMap.isEmpty()) return List.of();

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

        return new ArrayList<>(aggregated.values());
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
        String className = listing.getClass().getName();
        if (className.endsWith("EnchantBookForEmeralds")) {
            analyzeEnchantBookListing(listing, tier, level, out);
            return;
        }
        if (className.endsWith("EnchantedItemForEmeralds")) {
            analyzeEnchantedItemListing(listing, tier, out);
            return;
        }
        if (className.endsWith("TreasureMapForEmeralds")) {
            analyzeTreasureMapListing(listing, tier, out);
            return;
        }

        // General probe for all vanilla & modded ItemListings: min boundary, max boundary, and 64 samples
        probeOffer(listing, tier, dummy, new BoundaryRandomSource(false), out);
        probeOffer(listing, tier, dummy, new BoundaryRandomSource(true), out);
        for (int seed = 1; seed <= 64; seed++) {
            probeOffer(listing, tier, dummy, RandomSource.create(seed * 7919L + tier * 31L), out);
        }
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
                    String key = tier + "|" + bookId + "|" + enchId + "|" + lvl + "|" + emeraldId + "|" + bookId;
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
                            new ItemStack(Items.EMERALD, minCost),
                            emeraldId,
                            minCost,
                            maxCost,
                            new ItemStack(Items.BOOK),
                            BuiltInRegistries.ITEM.getKey(Items.BOOK),
                            1,
                            1,
                            name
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
            String name = displayStack.getHoverName().getString() + " (Random Enchant)";
            String key = tier + "|" + itemId + "|random_enchant|" + emeraldId;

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
                    new ItemStack(Items.EMERALD, minCost),
                    emeraldId,
                    minCost,
                    maxCost,
                    ItemStack.EMPTY,
                    null,
                    0,
                    0,
                    name
                )
            );
        } catch (Throwable t) {
            EasyAutoCyclerMod.LOGGER.debug("Failed analytical EnchantedItemForEmeralds inspection", t);
        }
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
        StringBuilder variantKey = new StringBuilder();

        ItemEnchantments stored = result.get(DataComponents.STORED_ENCHANTMENTS);
        if (stored != null && !stored.isEmpty()) {
            for (Holder<Enchantment> h : stored.keySet()) {
                enchId = h.unwrapKey().map(ResourceKey::location).orElse(null);
                enchLvl = stored.getLevel(h);
                enchMaxLvl = Math.max(1, h.value().getMaxLevel());
                variantKey.append(enchId).append(':').append(enchLvl).append(',');
            }
        }
        ItemEnchantments directEnch = result.get(DataComponents.ENCHANTMENTS);
        if (directEnch != null && !directEnch.isEmpty()) {
            for (Holder<Enchantment> h : directEnch.keySet()) {
                if (enchId == null) {
                    enchId = h.unwrapKey().map(ResourceKey::location).orElse(null);
                    enchLvl = directEnch.getLevel(h);
                    enchMaxLvl = Math.max(1, h.value().getMaxLevel());
                }
                variantKey.append(h.unwrapKey().map(ResourceKey::location).orElse(null))
                    .append(':').append(directEnch.getLevel(h)).append(',');
            }
        }

        PotionContents potion = result.get(DataComponents.POTION_CONTENTS);
        if (potion != null && potion.potion().isPresent()) {
            variantKey.append("pot=").append(potion.potion().get().unwrapKey().map(ResourceKey::location).orElse(null));
        }

        String displayName = result.getHoverName().getString();
        String key = tier + "|" + resultId + "|" + variantKey + "|" + costAId + "|" + costBId;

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
                costA,
                costAId,
                costA.getCount(),
                costA.getCount(),
                costB,
                costBId,
                costB.isEmpty() ? 0 : costB.getCount(),
                costB.isEmpty() ? 0 : costB.getCount(),
                displayName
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

    private static int getIntField(Object target, String preferredName, int fallback) {
        try {
            Field f = target.getClass().getDeclaredField(preferredName);
            f.setAccessible(true);
            return f.getInt(target);
        } catch (Throwable ignored) {
            return fallback;
        }
    }

    @SuppressWarnings("unchecked")
    private static <T> T getFieldByType(Object target, Class<T> type, T fallback) {
        for (Field f : target.getClass().getDeclaredFields()) {
            if (type.isAssignableFrom(f.getType())) {
                try {
                    f.setAccessible(true);
                    Object val = f.get(target);
                    if (val != null) {
                        return (T) val;
                    }
                } catch (Throwable ignored) {}
            }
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
