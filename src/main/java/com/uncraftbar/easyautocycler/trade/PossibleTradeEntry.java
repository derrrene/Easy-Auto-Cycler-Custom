package com.uncraftbar.easyautocycler.trade;

import com.uncraftbar.easyautocycler.filter.FilterEntry;
import net.minecraft.ChatFormatting;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Locale;

/**
 * Aggregated possible trade for a villager tier, including exact/probed lowest price range.
 */
public class PossibleTradeEntry {
    public record RandomEnchantOption(
        ResourceLocation id,
        String displayName,
        int minLevel,
        int maxLevel,
        int minEmeraldCost
    ) {}

    private final int tier;
    private final ItemStack resultStack;
    private final ResourceLocation resultItemId;
    private int minResultCount;
    private int maxResultCount;

    @Nullable private final ResourceLocation enchantmentId;
    private final int enchantmentLevel;
    private final int maxEnchantmentLevel;
    private final boolean randomEnchanted;
    private final List<RandomEnchantOption> possibleRandomEnchants;

    private final ItemStack costAStack;
    private final ResourceLocation costAItemId;
    private int minCostA;
    private int maxCostA;

    private final ItemStack costBStack;
    @Nullable private final ResourceLocation costBItemId;
    private int minCostB;
    private int maxCostB;

    private final String displayName;
    private final String searchText;
    private final EnumSet<GearCategory> gearCategories;
    private final int primaryGearSortOrder;
    @Nullable private Component cachedLowestPriceComponent;

    public PossibleTradeEntry(
        int tier,
        ItemStack resultStack,
        ResourceLocation resultItemId,
        int minResultCount,
        int maxResultCount,
        @Nullable ResourceLocation enchantmentId,
        int enchantmentLevel,
        int maxEnchantmentLevel,
        boolean randomEnchanted,
        ItemStack costAStack,
        ResourceLocation costAItemId,
        int minCostA,
        int maxCostA,
        ItemStack costBStack,
        @Nullable ResourceLocation costBItemId,
        int minCostB,
        int maxCostB,
        String displayName
    ) {
        this(
            tier, resultStack, resultItemId, minResultCount, maxResultCount,
            enchantmentId, enchantmentLevel, maxEnchantmentLevel, randomEnchanted,
            List.of(),
            costAStack, costAItemId, minCostA, maxCostA,
            costBStack, costBItemId, minCostB, maxCostB,
            displayName
        );
    }

    public PossibleTradeEntry(
        int tier,
        ItemStack resultStack,
        ResourceLocation resultItemId,
        int minResultCount,
        int maxResultCount,
        @Nullable ResourceLocation enchantmentId,
        int enchantmentLevel,
        int maxEnchantmentLevel,
        boolean randomEnchanted,
        List<RandomEnchantOption> possibleRandomEnchants,
        ItemStack costAStack,
        ResourceLocation costAItemId,
        int minCostA,
        int maxCostA,
        ItemStack costBStack,
        @Nullable ResourceLocation costBItemId,
        int minCostB,
        int maxCostB,
        String displayName
    ) {
        this(
            tier, resultStack, resultItemId, minResultCount, maxResultCount,
            enchantmentId, enchantmentLevel, maxEnchantmentLevel, randomEnchanted,
            possibleRandomEnchants,
            costAStack, costAItemId, minCostA, maxCostA,
            costBStack, costBItemId, minCostB, maxCostB,
            displayName,
            EnumSet.noneOf(GearCategory.class),
            999
        );
    }

    public PossibleTradeEntry(
        int tier,
        ItemStack resultStack,
        ResourceLocation resultItemId,
        int minResultCount,
        int maxResultCount,
        @Nullable ResourceLocation enchantmentId,
        int enchantmentLevel,
        int maxEnchantmentLevel,
        boolean randomEnchanted,
        List<RandomEnchantOption> possibleRandomEnchants,
        ItemStack costAStack,
        ResourceLocation costAItemId,
        int minCostA,
        int maxCostA,
        ItemStack costBStack,
        @Nullable ResourceLocation costBItemId,
        int minCostB,
        int maxCostB,
        String displayName,
        @Nullable EnumSet<GearCategory> gearCategories,
        int primaryGearSortOrder
    ) {
        this.tier = tier;
        this.resultStack = resultStack.copy();
        this.resultItemId = resultItemId;
        this.minResultCount = minResultCount;
        this.maxResultCount = maxResultCount;
        this.enchantmentId = enchantmentId;
        this.enchantmentLevel = enchantmentLevel;
        this.maxEnchantmentLevel = Math.max(1, maxEnchantmentLevel);
        this.randomEnchanted = randomEnchanted;
        this.possibleRandomEnchants = possibleRandomEnchants == null ? List.of() : List.copyOf(possibleRandomEnchants);
        this.costAStack = costAStack.copy();
        this.costAItemId = costAItemId;
        this.minCostA = minCostA;
        this.maxCostA = maxCostA;
        this.costBStack = costBStack.copy();
        this.costBItemId = costBItemId;
        this.minCostB = minCostB;
        this.maxCostB = maxCostB;
        this.displayName = displayName;
        this.gearCategories = (gearCategories == null || gearCategories.isEmpty())
            ? EnumSet.noneOf(GearCategory.class)
            : EnumSet.copyOf(gearCategories);
        this.primaryGearSortOrder = primaryGearSortOrder;

        StringBuilder sb = new StringBuilder();
        sb.append(displayName).append(' ');
        sb.append(resultItemId.toString()).append(' ').append(resultItemId.getPath()).append(' ');
        if (enchantmentId != null) {
            sb.append(enchantmentId.toString()).append(' ').append(enchantmentId.getPath()).append(' ');
        }
        for (RandomEnchantOption opt : this.possibleRandomEnchants) {
            sb.append(opt.displayName()).append(' ')
              .append(opt.id().toString()).append(' ')
              .append(opt.id().getPath()).append(' ');
        }
        for (GearCategory cat : this.gearCategories) {
            String kw = cat.keywords();
            if (!kw.isEmpty()) {
                sb.append(kw).append(' ');
            }
        }
        sb.append(costAStack.getHoverName().getString()).append(' ');
        sb.append(costAItemId.toString()).append(' ').append(costAItemId.getPath()).append(' ');
        if (!costBStack.isEmpty() && costBItemId != null) {
            sb.append(costBStack.getHoverName().getString()).append(' ');
            sb.append(costBItemId.toString()).append(' ');
        }
        this.searchText = sb.toString().toLowerCase(Locale.ROOT);
    }

    public void mergeCosts(int otherMinA, int otherMaxA, int otherMinB, int otherMaxB, int otherMinRes, int otherMaxRes) {
        this.minCostA = Math.min(this.minCostA, otherMinA);
        this.maxCostA = Math.max(this.maxCostA, otherMaxA);
        if (otherMinB > 0) {
            this.minCostB = this.minCostB <= 0 ? otherMinB : Math.min(this.minCostB, otherMinB);
        }
        this.maxCostB = Math.max(this.maxCostB, otherMaxB);
        this.minResultCount = Math.min(this.minResultCount, otherMinRes);
        this.maxResultCount = Math.max(this.maxResultCount, otherMaxRes);
        this.cachedLowestPriceComponent = null;
    }

    public int getTier() { return tier; }
    public ItemStack getResultStack() { return resultStack; }
    public ResourceLocation getResultItemId() { return resultItemId; }
    public int getMinResultCount() { return minResultCount; }
    public int getMaxResultCount() { return maxResultCount; }
    @Nullable public ResourceLocation getEnchantmentId() { return enchantmentId; }
    public int getEnchantmentLevel() { return enchantmentLevel; }
    public int getMaxEnchantmentLevel() { return maxEnchantmentLevel; }
    public boolean isMaxLevelEnchantment() { return enchantmentId == null || enchantmentLevel >= maxEnchantmentLevel; }
    public boolean isRandomEnchanted() { return randomEnchanted; }
    public List<RandomEnchantOption> getPossibleRandomEnchants() { return possibleRandomEnchants; }
    public boolean hasPossibleRandomEnchants() { return !possibleRandomEnchants.isEmpty(); }
    public ItemStack getCostAStack() { return costAStack; }
    public ResourceLocation getCostAItemId() { return costAItemId; }
    public int getMinCostA() { return minCostA; }
    public int getMaxCostA() { return maxCostA; }
    public ItemStack getCostBStack() { return costBStack; }
    @Nullable public ResourceLocation getCostBItemId() { return costBItemId; }
    public int getMinCostB() { return minCostB; }
    public int getMaxCostB() { return maxCostB; }
    public String getDisplayName() { return displayName; }

    public boolean matchesGear(@Nullable GearCategory filter) {
        if (filter == null || filter == GearCategory.ALL) return true;
        return gearCategories.contains(filter);
    }

    public int getPrimaryGearSortOrder() {
        return primaryGearSortOrder;
    }

    public boolean matchesSearch(String lowerQuery) {
        if (lowerQuery == null || lowerQuery.isEmpty()) return true;
        return searchText.contains(lowerQuery);
    }

    public boolean isCyclable() {
        return tier == 1;
    }

    public boolean isEmeraldCost() {
        return costAStack.is(Items.EMERALD);
    }

    public String formatPriceRange() {
        return minCostA == maxCostA ? String.valueOf(minCostA) : minCostA + "-" + maxCostA;
    }

    public String formatResultCountRange() {
        if (minResultCount == 1 && maxResultCount == 1) return "";
        return minResultCount == maxResultCount ? " x" + minResultCount : " x" + minResultCount + "-" + maxResultCount;
    }

    public Component getLowestPriceComponent() {
        if (cachedLowestPriceComponent != null) {
            return cachedLowestPriceComponent;
        }
        String costUnit = isEmeraldCost() ? "em" : costAStack.getHoverName().getString();
        MutableComponent comp = Component.empty();
        if (minCostA < maxCostA) {
            comp.append(Component.literal("Lowest: " + minCostA + " " + costUnit).withStyle(ChatFormatting.GREEN));
            comp.append(Component.literal(" (" + minCostA + "-" + maxCostA + ")").withStyle(ChatFormatting.GRAY));
        } else {
            comp.append(Component.literal("Fixed: " + minCostA + " " + costUnit).withStyle(ChatFormatting.AQUA));
        }
        if (!costBStack.isEmpty() && minCostB > 0) {
            comp.append(Component.literal(" + " + minCostB + " " + costBStack.getHoverName().getString())
                .withStyle(ChatFormatting.DARK_GRAY));
        }
        cachedLowestPriceComponent = comp;
        return comp;
    }

    public FilterEntry toLowestPriceFilter() {
        FilterEntry entry = new FilterEntry();
        entry.setEnabled(true);
        if (enchantmentId != null) {
            entry.setEnchantmentId(enchantmentId);
            entry.setEnchantmentLevel(Math.max(1, enchantmentLevel));
            ResourceLocation bookId = BuiltInRegistries.ITEM.getKey(Items.ENCHANTED_BOOK);
            if (!resultItemId.equals(bookId)) {
                entry.setItemId(resultItemId);
            }
        } else {
            entry.setItemId(resultItemId);
            entry.setMinCount(Math.max(1, minResultCount));
        }
        entry.setPaymentItemId(isEmeraldCost() ? null : costAItemId);
        entry.setAnyPaymentItem(false);
        entry.setMaxPrice(Math.max(1, Math.min(64, minCostA)));
        return entry;
    }
}
