package com.uncraftbar.easyautocycler.trade;

import com.uncraftbar.easyautocycler.EasyAutoCyclerMod;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.npc.WanderingTrader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Tracks the most recently interacted villager (entity or Easy Villagers trader block)
 * so the mod knows which profession, biome type, and level is open in MerchantScreen.
 */
public final class VillagerContextTracker {
    public static final VillagerContextTracker INSTANCE = new VillagerContextTracker();
    private static final long CONTEXT_TTL_MS = 15_000L;
    private static final Map<Class<?>, Optional<Method>> BLOCK_ENTITY_METHOD_CACHE = new HashMap<>();

    @Nullable private VillagerProfession lastProfession;
    private VillagerType lastVillagerType = VillagerType.PLAINS;
    private int lastLevel = 1;
    private boolean lastWanderingTrader = false;
    private long lastInteractionMs = 0L;

    private VillagerContextTracker() {}

    public record VillagerContext(
        @Nullable VillagerProfession profession,
        VillagerType villagerType,
        int level,
        boolean wanderingTrader,
        String displayLabel
    ) {
        public String professionKey() {
            return VillagerContextTracker.professionKey(profession, wanderingTrader);
        }
    }

    @SubscribeEvent
    public void onEntityInteract(PlayerInteractEvent.EntityInteract event) {
        if (!event.getLevel().isClientSide()) return;
        Entity target = event.getTarget();
        if (target instanceof Villager villager) {
            recordVillagerData(villager.getVillagerData());
        } else if (target instanceof WanderingTrader) {
            lastProfession = null;
            lastVillagerType = VillagerType.PLAINS;
            lastLevel = 1;
            lastWanderingTrader = true;
            lastInteractionMs = System.currentTimeMillis();
        }
    }

    @SubscribeEvent
    public void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
        if (!event.getLevel().isClientSide()) return;
        BlockEntity be = event.getLevel().getBlockEntity(event.getPos());
        if (be == null) return;
        String className = be.getClass().getName();
        if (!className.startsWith("de.maxhenkel.easyvillagers.")) return;

        try {
            Optional<Method> getVillagerOpt = BLOCK_ENTITY_METHOD_CACHE.computeIfAbsent(be.getClass(), cls -> {
                try {
                    return Optional.of(cls.getMethod("getVillagerEntity"));
                } catch (NoSuchMethodException ignored) {
                    return Optional.empty();
                }
            });
            if (getVillagerOpt.isPresent()) {
                Object result = getVillagerOpt.get().invoke(be);
                if (result instanceof Villager villager) {
                    recordVillagerData(villager.getVillagerData());
                }
            }
        } catch (Exception e) {
            EasyAutoCyclerMod.LOGGER.debug("Could not read Easy Villagers block entity villager data", e);
        }
    }

    @SubscribeEvent
    public void onLoggingIn(ClientPlayerNetworkEvent.LoggingIn event) {
        clear();
        VillagerTradeAnalyzer.clearCache();
    }

    @SubscribeEvent
    public void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        clear();
        VillagerTradeAnalyzer.clearCache();
    }

    private void recordVillagerData(VillagerData data) {
        if (data == null) return;
        this.lastProfession = data.getProfession();
        this.lastVillagerType = data.getType();
        this.lastLevel = Math.max(1, data.getLevel());
        this.lastWanderingTrader = false;
        this.lastInteractionMs = System.currentTimeMillis();
    }

    public void clear() {
        this.lastProfession = null;
        this.lastVillagerType = VillagerType.PLAINS;
        this.lastLevel = 1;
        this.lastWanderingTrader = false;
        this.lastInteractionMs = 0L;
    }

    public VillagerContext resolveForScreen(@Nullable MerchantScreen screen) {
        int menuLevel = screen != null ? Math.max(1, screen.getMenu().getTraderLevel()) : 1;
        VillagerContext titleMatch = screen != null ? matchScreenTitle(screen, menuLevel) : null;
        long age = System.currentTimeMillis() - lastInteractionMs;

        if (age <= CONTEXT_TTL_MS && (lastWanderingTrader || (lastProfession != null && lastProfession != VillagerProfession.NONE))) {
            boolean agreesWithTitle = titleMatch == null
                || (titleMatch.wanderingTrader() == lastWanderingTrader
                    && Objects.equals(titleMatch.profession(), lastProfession));
            if (agreesWithTitle) {
                int resolvedLevel = screen != null ? menuLevel : lastLevel;
                String label = formatProfessionName(lastProfession, lastWanderingTrader);
                return new VillagerContext(lastProfession, lastVillagerType, resolvedLevel, lastWanderingTrader, label);
            }
        }

        if (titleMatch != null) {
            return titleMatch;
        }

        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.player != null) {
            List<Entity> nearby = mc.level.getEntities(mc.player, mc.player.getBoundingBox().inflate(6.0));
            Entity closest = null;
            double bestDist = Double.MAX_VALUE;
            for (Entity entity : nearby) {
                if (entity instanceof Villager || entity instanceof WanderingTrader) {
                    double d = entity.distanceToSqr(mc.player);
                    if (d < bestDist) {
                        bestDist = d;
                        closest = entity;
                    }
                }
            }
            if (closest instanceof Villager villager) {
                VillagerData data = villager.getVillagerData();
                if (data.getProfession() != VillagerProfession.NONE && data.getProfession() != VillagerProfession.NITWIT) {
                    return new VillagerContext(data.getProfession(), data.getType(),
                        screen != null ? menuLevel : Math.max(1, data.getLevel()),
                        false, formatProfessionName(data.getProfession(), false));
                }
            } else if (closest instanceof WanderingTrader) {
                return new VillagerContext(null, VillagerType.PLAINS, 1, true, formatProfessionName(null, true));
            }
        }

        return new VillagerContext(
            VillagerProfession.LIBRARIAN,
            VillagerType.PLAINS,
            menuLevel,
            false,
            formatProfessionName(VillagerProfession.LIBRARIAN, false)
        );
    }

    @Nullable
    private VillagerContext matchScreenTitle(MerchantScreen screen, int menuLevel) {
        String title = screen.getTitle().getString().toLowerCase(Locale.ROOT);
        if (title.isEmpty()) return null;

        String wandererName = Component.translatable("entity.minecraft.wandering_trader").getString().toLowerCase(Locale.ROOT);
        if (!wandererName.isEmpty() && (title.equals(wandererName) || title.contains(wandererName))) {
            return new VillagerContext(null, VillagerType.PLAINS, 1, true, formatProfessionName(null, true));
        }

        VillagerProfession bestProf = null;
        int bestMatchLen = -1;
        for (VillagerProfession prof : BuiltInRegistries.VILLAGER_PROFESSION) {
            if (prof == VillagerProfession.NONE || prof == VillagerProfession.NITWIT) continue;
            String profDisplay = formatProfessionName(prof, false).toLowerCase(Locale.ROOT);
            ResourceLocation key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(prof);
            String path = key != null ? key.getPath().replace('_', ' ').toLowerCase(Locale.ROOT) : "";
            if ((!profDisplay.isEmpty() && title.equals(profDisplay)) || (!path.isEmpty() && title.equals(path))) {
                return new VillagerContext(prof, VillagerType.PLAINS, menuLevel, false, formatProfessionName(prof, false));
            }
            int matchLen = -1;
            if (!profDisplay.isEmpty() && title.contains(profDisplay)) {
                matchLen = Math.max(matchLen, profDisplay.length());
            }
            if (!path.isEmpty() && title.contains(path)) {
                matchLen = Math.max(matchLen, path.length());
            }
            if (matchLen > bestMatchLen) {
                bestMatchLen = matchLen;
                bestProf = prof;
            }
        }
        return bestProf != null
            ? new VillagerContext(bestProf, VillagerType.PLAINS, menuLevel, false, formatProfessionName(bestProf, false))
            : null;
    }

    public static String professionKey(@Nullable VillagerProfession profession, boolean wanderingTrader) {
        if (wanderingTrader || profession == null) {
            return "minecraft:wandering_trader";
        }
        ResourceLocation key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
        return key != null ? key.toString() : "minecraft:librarian";
    }

    public static String formatProfessionName(@Nullable VillagerProfession profession, boolean wanderingTrader) {
        if (wanderingTrader || profession == null) {
            return Component.translatable("entity.minecraft.wandering_trader").getString();
        }
        ResourceLocation key = BuiltInRegistries.VILLAGER_PROFESSION.getKey(profession);
        if (key == null) {
            return profession.toString();
        }
        String translationKey = "entity." + key.getNamespace() + ".villager." + key.getPath();
        Component translated = Component.translatable(translationKey);
        String str = translated.getString();
        if (!str.equals(translationKey)) {
            return str;
        }
        String fallbackKey = "entity.minecraft.villager." + key.getPath();
        String fallbackStr = Component.translatable(fallbackKey).getString();
        if (!fallbackStr.equals(fallbackKey)) {
            return fallbackStr;
        }
        return prettifyPath(key.getPath());
    }

    private static String prettifyPath(String path) {
        String[] parts = path.split("_");
        StringBuilder sb = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) continue;
            if (sb.length() > 0) sb.append(' ');
            sb.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return sb.toString();
    }
}
