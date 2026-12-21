package com.uncraftbar.easyautocycler.trade;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.AnimalArmorItem;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.AxeItem;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.BrushItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ElytraItem;
import net.minecraft.world.item.FishingRodItem;
import net.minecraft.world.item.FlintAndSteelItem;
import net.minecraft.world.item.HoeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MaceItem;
import net.minecraft.world.item.PickaxeItem;
import net.minecraft.world.item.ShearsItem;
import net.minecraft.world.item.ShieldItem;
import net.minecraft.world.item.ShovelItem;
import net.minecraft.world.item.SwordItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.Locale;

/**
 * Equipment and tool categories used to filter, search, and sort villager trades and enchanted books.
 */
public enum GearCategory {
    ALL("gui.easyautocycler.trades.gear.all", ""),
    ARMOR("gui.easyautocycler.trades.gear.armor", "armor armour"),
    HELMET("gui.easyautocycler.trades.gear.helmet", "helmet helm hat cap armor"),
    CHESTPLATE("gui.easyautocycler.trades.gear.chestplate", "chestplate chest tunic elytra armor"),
    LEGGINGS("gui.easyautocycler.trades.gear.leggings", "leggings legs pants armor"),
    BOOTS("gui.easyautocycler.trades.gear.boots", "boots boot shoes armor"),
    SWORD("gui.easyautocycler.trades.gear.sword", "sword blade weapon"),
    PICKAXE("gui.easyautocycler.trades.gear.pickaxe", "pickaxe pick tool tools"),
    AXE("gui.easyautocycler.trades.gear.axe", "axe hatchet tool tools weapon"),
    SHOVEL("gui.easyautocycler.trades.gear.shovel", "shovel spade tool tools"),
    HOE("gui.easyautocycler.trades.gear.hoe", "hoe tool tools"),
    BOW("gui.easyautocycler.trades.gear.bow", "bow crossbow ranged weapon"),
    TRIDENT("gui.easyautocycler.trades.gear.trident", "trident mace weapon"),
    TOOLS("gui.easyautocycler.trades.gear.tools", "tool tools");

    private final String langKey;
    private final String keywords;

    GearCategory(String langKey, String keywords) {
        this.langKey = langKey;
        this.keywords = keywords;
    }

    public Component label() {
        return Component.translatable(langKey);
    }

    public String keywords() {
        return keywords;
    }

    // Lazily initialized probe stacks so ItemStack is never created before registries are ready.
    @Nullable private static ItemStack probeHelmet;
    @Nullable private static ItemStack probeChestplate;
    @Nullable private static ItemStack probeElytra;
    @Nullable private static ItemStack probeLeggings;
    @Nullable private static ItemStack probeBoots;
    @Nullable private static ItemStack probeSword;
    @Nullable private static ItemStack probePickaxe;
    @Nullable private static ItemStack probeAxe;
    @Nullable private static ItemStack probeShovel;
    @Nullable private static ItemStack probeHoe;
    @Nullable private static ItemStack probeBow;
    @Nullable private static ItemStack probeCrossbow;
    @Nullable private static ItemStack probeTrident;
    @Nullable private static ItemStack probeMace;
    @Nullable private static ItemStack probeFishingRod;
    @Nullable private static ItemStack probeShears;
    @Nullable private static ItemStack probeFlintAndSteel;
    @Nullable private static ItemStack probeBrush;
    @Nullable private static ItemStack probeShield;

    private static void ensureProbes() {
        if (probeHelmet != null) return;
        probeHelmet = new ItemStack(Items.DIAMOND_HELMET);
        probeChestplate = new ItemStack(Items.DIAMOND_CHESTPLATE);
        probeElytra = new ItemStack(Items.ELYTRA);
        probeLeggings = new ItemStack(Items.DIAMOND_LEGGINGS);
        probeBoots = new ItemStack(Items.DIAMOND_BOOTS);
        probeSword = new ItemStack(Items.DIAMOND_SWORD);
        probePickaxe = new ItemStack(Items.DIAMOND_PICKAXE);
        probeAxe = new ItemStack(Items.DIAMOND_AXE);
        probeShovel = new ItemStack(Items.DIAMOND_SHOVEL);
        probeHoe = new ItemStack(Items.DIAMOND_HOE);
        probeBow = new ItemStack(Items.BOW);
        probeCrossbow = new ItemStack(Items.CROSSBOW);
        probeTrident = new ItemStack(Items.TRIDENT);
        probeMace = new ItemStack(Items.MACE);
        probeFishingRod = new ItemStack(Items.FISHING_ROD);
        probeShears = new ItemStack(Items.SHEARS);
        probeFlintAndSteel = new ItemStack(Items.FLINT_AND_STEEL);
        probeBrush = new ItemStack(Items.BRUSH);
        probeShield = new ItemStack(Items.SHIELD);
    }

    public static EnumSet<GearCategory> classifyItem(ItemStack stack, @Nullable ResourceLocation itemId) {
        EnumSet<GearCategory> cats = EnumSet.noneOf(GearCategory.class);
        if (stack.isEmpty()) return cats;

        Item item = stack.getItem();
        if (item instanceof ArmorItem armor) {
            switch (armor.getType()) {
                case HELMET -> {
                    cats.add(HELMET);
                    cats.add(ARMOR);
                }
                case CHESTPLATE -> {
                    cats.add(CHESTPLATE);
                    cats.add(ARMOR);
                }
                case LEGGINGS -> {
                    cats.add(LEGGINGS);
                    cats.add(ARMOR);
                }
                case BOOTS -> {
                    cats.add(BOOTS);
                    cats.add(ARMOR);
                }
                case BODY -> cats.add(ARMOR);
            }
        } else if (item instanceof ElytraItem) {
            cats.add(CHESTPLATE);
            cats.add(ARMOR);
        } else if (item instanceof AnimalArmorItem) {
            cats.add(ARMOR);
        } else if (item instanceof SwordItem) {
            cats.add(SWORD);
        } else if (item instanceof PickaxeItem) {
            cats.add(PICKAXE);
            cats.add(TOOLS);
        } else if (item instanceof AxeItem) {
            cats.add(AXE);
            cats.add(TOOLS);
        } else if (item instanceof ShovelItem) {
            cats.add(SHOVEL);
            cats.add(TOOLS);
        } else if (item instanceof HoeItem) {
            cats.add(HOE);
            cats.add(TOOLS);
        } else if (item instanceof BowItem || item instanceof CrossbowItem) {
            cats.add(BOW);
        } else if (item instanceof TridentItem || item instanceof MaceItem) {
            cats.add(TRIDENT);
        } else if (item instanceof FishingRodItem
                || item instanceof ShearsItem
                || item instanceof FlintAndSteelItem
                || item instanceof BrushItem
                || item instanceof ShieldItem) {
            cats.add(TOOLS);
        }

        if (cats.isEmpty() && itemId != null) {
            String path = itemId.getPath().toLowerCase(Locale.ROOT);
            if (path.contains("helmet")) {
                cats.add(HELMET);
                cats.add(ARMOR);
            } else if (path.contains("chestplate")) {
                cats.add(CHESTPLATE);
                cats.add(ARMOR);
            } else if (path.contains("leggings")) {
                cats.add(LEGGINGS);
                cats.add(ARMOR);
            } else if (path.contains("boots") || path.contains("_boot")) {
                cats.add(BOOTS);
                cats.add(ARMOR);
            } else if (path.contains("pickaxe")) {
                cats.add(PICKAXE);
                cats.add(TOOLS);
            } else if (path.contains("_axe") || path.equals("axe")) {
                cats.add(AXE);
                cats.add(TOOLS);
            } else if (path.contains("sword")) {
                cats.add(SWORD);
            } else if (path.contains("shovel") || path.contains("spade")) {
                cats.add(SHOVEL);
                cats.add(TOOLS);
            } else if (path.contains("_hoe") || path.equals("hoe")) {
                cats.add(HOE);
                cats.add(TOOLS);
            } else if (path.contains("crossbow") || path.contains("_bow") || path.equals("bow")) {
                cats.add(BOW);
            } else if (path.contains("trident") || path.contains("mace")) {
                cats.add(TRIDENT);
            } else if (path.contains("armor")) {
                cats.add(ARMOR);
            }
        }
        return cats;
    }

    public static EnumSet<GearCategory> classifyEnchantment(@Nullable Enchantment ench) {
        EnumSet<GearCategory> cats = EnumSet.noneOf(GearCategory.class);
        if (ench == null) return cats;
        ensureProbes();

        boolean anyArmor = false;
        if (ench.canEnchant(probeHelmet)) {
            cats.add(HELMET);
            anyArmor = true;
        }
        if (ench.canEnchant(probeChestplate) || ench.canEnchant(probeElytra)) {
            cats.add(CHESTPLATE);
            anyArmor = true;
        }
        if (ench.canEnchant(probeLeggings)) {
            cats.add(LEGGINGS);
            anyArmor = true;
        }
        if (ench.canEnchant(probeBoots)) {
            cats.add(BOOTS);
            anyArmor = true;
        }
        if (anyArmor) {
            cats.add(ARMOR);
        }

        if (ench.canEnchant(probeSword)) {
            cats.add(SWORD);
        }

        boolean anyTool = false;
        if (ench.canEnchant(probePickaxe)) {
            cats.add(PICKAXE);
            anyTool = true;
        }
        if (ench.canEnchant(probeAxe)) {
            cats.add(AXE);
            anyTool = true;
        }
        if (ench.canEnchant(probeShovel)) {
            cats.add(SHOVEL);
            anyTool = true;
        }
        if (ench.canEnchant(probeHoe)) {
            cats.add(HOE);
            anyTool = true;
        }
        if (ench.canEnchant(probeBow) || ench.canEnchant(probeCrossbow)) {
            cats.add(BOW);
        }
        if (ench.canEnchant(probeTrident) || ench.canEnchant(probeMace)) {
            cats.add(TRIDENT);
        }
        if (ench.canEnchant(probeFishingRod)
                || ench.canEnchant(probeShears)
                || ench.canEnchant(probeFlintAndSteel)
                || ench.canEnchant(probeBrush)
                || ench.canEnchant(probeShield)) {
            anyTool = true;
        }
        if (anyTool) {
            cats.add(TOOLS);
        }
        return cats;
    }

    public static int primarySortOrder(EnumSet<GearCategory> cats, boolean isBook) {
        if (cats == null || cats.isEmpty()) return 999;

        boolean hasArmor = cats.contains(ARMOR);
        boolean hasWeaponOrTool = cats.contains(SWORD) || cats.contains(PICKAXE) || cats.contains(AXE)
            || cats.contains(SHOVEL) || cats.contains(HOE) || cats.contains(BOW)
            || cats.contains(TRIDENT) || cats.contains(TOOLS);

        if (isBook && hasArmor && hasWeaponOrTool) {
            return 150;
        }
        if (cats.contains(HELMET) && cats.contains(CHESTPLATE) && cats.contains(LEGGINGS) && cats.contains(BOOTS)) {
            return 140;
        }
        if (cats.contains(SWORD) && !cats.contains(PICKAXE)) {
            return 10;
        }
        if (cats.contains(PICKAXE) && cats.contains(SHOVEL) && cats.contains(AXE)) {
            return 55;
        }
        if (cats.contains(SWORD)) return 10;
        if (cats.contains(AXE)) return 20;
        if (cats.contains(PICKAXE)) return 30;
        if (cats.contains(SHOVEL)) return 40;
        if (cats.contains(HOE)) return 50;
        if (cats.contains(TOOLS)) return 55;
        if (cats.contains(BOW)) return 60;
        if (cats.contains(TRIDENT)) return 70;
        if (cats.contains(HELMET)) return 100;
        if (cats.contains(CHESTPLATE)) return 110;
        if (cats.contains(LEGGINGS)) return 120;
        if (cats.contains(BOOTS)) return 130;
        if (hasArmor) return 140;
        return 999;
    }
}
