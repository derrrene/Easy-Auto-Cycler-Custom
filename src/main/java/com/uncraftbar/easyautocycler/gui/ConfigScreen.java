package com.uncraftbar.easyautocycler.gui;

import com.uncraftbar.easyautocycler.AutomationManager;
import com.uncraftbar.easyautocycler.filter.FilterEntry;
import com.uncraftbar.easyautocycler.trade.GearCategory;
import com.uncraftbar.easyautocycler.trade.PossibleTradeEntry;
import com.uncraftbar.easyautocycler.trade.VillagerContextTracker;
import com.uncraftbar.easyautocycler.trade.VillagerTradeAnalyzer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Unified configuration dashboard with two tabs:
 * 1) Filters & Settings (trade filters, cycle speed delay, quit timer, max cycles)
 * 2) Possible Trades (all possible villager trades, lowest prices, max-level book filter)
 */
public class ConfigScreen extends Screen {
    public enum Tab {
        FILTERS,
        POSSIBLE_TRADES
    }

    public enum SortMode {
        BY_LEVEL("gui.easyautocycler.trades.sort.level"),
        LOWEST_PRICE("gui.easyautocycler.trades.sort.price"),
        NAME("gui.easyautocycler.trades.sort.name"),
        BY_GEAR("gui.easyautocycler.trades.sort.gear");

        private final String langKey;

        SortMode(String langKey) {
            this.langKey = langKey;
        }

        public Component label() {
            return Component.translatable(langKey);
        }
    }

    private static final int HEADER_HEIGHT = 34;
    private static final int TAB_BAR_HEIGHT = 22;
    private static final int PROF_BAR_HEIGHT = 24;
    private static final int SETTINGS_HEIGHT = 48;
    private static final int FOOTER_HEIGHT = 34;
    private static final int FILTER_ROW_HEIGHT = 38;
    private static final int TRADE_ROW_HEIGHT = 36;

    @Nullable private final Screen previousScreen;
    private final boolean openedFromMerchant;
    private Tab activeTab;

    // Tab 1: Per-profession filters & settings state
    private final Map<String, List<FilterEntry>> draftFiltersByProfession = new LinkedHashMap<>();
    private final Map<String, List<FilterEntry>> originalFiltersByProfession = new LinkedHashMap<>();
    private final Map<String, Boolean> draftMatchAnyByProfession = new LinkedHashMap<>();
    private final Map<String, Boolean> originalMatchAnyByProfession = new LinkedHashMap<>();

    private String cycleDelayValue;
    private String quitSecondsValue;
    private String maxCyclesValue;
    private final String originalCycleDelay;
    private final String originalQuitSeconds;
    private final String originalMaxCycles;

    // Tab 2: Possible Trades state
    private final VillagerType villagerType;
    private final List<@Nullable VillagerProfession> professionChoices = new ArrayList<>();
    private int selectedChoiceIndex = 0;
    private final int initialChoiceIndex;
    private List<PossibleTradeEntry> allTrades = List.of();
    private List<PossibleTradeEntry> filteredTrades = List.of();
    private int tierFilter = 0; // 0 = All, 1..5 = level
    private GearCategory gearFilter = GearCategory.ALL;
    private SortMode sortMode = SortMode.BY_LEVEL;
    private boolean maxLevelBooksOnly = false;
    private String searchQuery = "";

    // Shared UI state
    private GuiLayout.Bounds panel;
    private Button filtersTabButton;
    private Button tradesTabButton;

    // Tab 1 widgets
    private ScrollableContainer filtersContainer;
    private CycleButton<Boolean> matchModeButton;
    private EditBox cycleDelayInput;
    private EditBox quitSecondsInput;
    private EditBox maxCyclesInput;

    // Tab 2 widgets
    private EditBox searchBox;
    private ScrollableContainer tradesContainer;
    @Nullable private ItemStack pendingTooltipStack = null;
    @Nullable private List<Component> pendingCustomTooltip = null;
    private int pendingTooltipX = 0;
    private int pendingTooltipY = 0;

    private Component errorText = Component.empty();
    private Component statusBanner = Component.empty();
    private long statusExpiresMs = 0L;
    private boolean cachedDirty = false;
    private String cachedSpeedCaption = "Max";
    @Nullable private FormattedCharSequence cachedLowestBanner = null;

    public ConfigScreen(@Nullable Screen previousScreen, Component title) {
        this(previousScreen, title, Tab.FILTERS);
    }

    public ConfigScreen(@Nullable Screen previousScreen, Component title, Tab initialTab) {
        super(title);
        this.previousScreen = previousScreen;
        this.openedFromMerchant = previousScreen instanceof MerchantScreen;
        this.activeTab = initialTab;

        AutomationManager.INSTANCE.reloadClientSettings();
        AutomationManager.INSTANCE.reconcileMismatchedProfessionFilters(Minecraft.getInstance().level);
        copyProfileMap(AutomationManager.INSTANCE.getAllFiltersByProfession(), draftFiltersByProfession);
        copyProfileMap(draftFiltersByProfession, originalFiltersByProfession);
        draftMatchAnyByProfession.putAll(AutomationManager.INSTANCE.getAllMatchAnyByProfession());
        originalMatchAnyByProfession.putAll(draftMatchAnyByProfession);

        this.originalCycleDelay = String.valueOf(AutomationManager.INSTANCE.getCycleDelayTicks());
        this.originalQuitSeconds = String.valueOf(AutomationManager.INSTANCE.getQuitAfterSeconds());
        this.originalMaxCycles = String.valueOf(AutomationManager.INSTANCE.getMaxCycles());
        this.cycleDelayValue = originalCycleDelay;
        this.quitSecondsValue = originalQuitSeconds;
        this.maxCyclesValue = originalMaxCycles;
        this.cachedSpeedCaption = formatSpeedCaption(cycleDelayValue);

        MerchantScreen merchantScreen = previousScreen instanceof MerchantScreen ms ? ms : null;
        VillagerContextTracker.VillagerContext ctx = VillagerContextTracker.INSTANCE.resolveForScreen(merchantScreen);
        this.villagerType = ctx.villagerType() != null ? ctx.villagerType() : VillagerType.PLAINS;

        professionChoices.addAll(VillagerTradeAnalyzer.getAvailableProfessions());
        professionChoices.add(null); // Wandering Trader
        if (ctx.wanderingTrader()) {
            selectedChoiceIndex = professionChoices.size() - 1;
        } else if (ctx.profession() != null) {
            int idx = professionChoices.indexOf(ctx.profession());
            selectedChoiceIndex = idx >= 0 ? idx : 0;
        }
        this.initialChoiceIndex = selectedChoiceIndex;
    }

    @Override
    protected void init() {
        super.init();
        panel = GuiLayout.panelWithRightReserve(
            width, height, 460, height - GuiTheme.OUTER_MARGIN * 2, ModList.get().isLoaded("jei"));
        int left = panel.innerLeft();
        int contentWidth = panel.innerWidth();

        // Tab Bar
        int tabY = panel.y() + HEADER_HEIGHT;
        int tabWidth = (contentWidth - GuiTheme.GAP) / 2;
        filtersTabButton = addRenderableWidget(Button.builder(
                Component.translatable("gui.easyautocycler.tab.filters", currentFilters().size()),
                b -> switchTab(Tab.FILTERS))
            .pos(left, tabY).size(tabWidth, GuiTheme.CONTROL_HEIGHT).build());
        tradesTabButton = addRenderableWidget(Button.builder(
                Component.translatable("gui.easyautocycler.tab.possible_trades"),
                b -> switchTab(Tab.POSSIBLE_TRADES))
            .pos(left + tabWidth + GuiTheme.GAP, tabY).size(contentWidth - tabWidth - GuiTheme.GAP, GuiTheme.CONTROL_HEIGHT).build());

        // Shared Profession Header (arrows shown on Possible Trades or when opened outside MerchantScreen)
        int profY = tabY + TAB_BAR_HEIGHT + 2;
        if (showProfessionArrows()) {
            int arrowWidth = 22;
            addRenderableWidget(Button.builder(Component.literal("<"), b -> switchProfession(-1))
                .pos(left, profY).size(arrowWidth, GuiTheme.CONTROL_HEIGHT).build());
            addRenderableWidget(Button.builder(Component.literal(">"), b -> switchProfession(1))
                .pos(left + contentWidth - arrowWidth, profY).size(arrowWidth, GuiTheme.CONTROL_HEIGHT).build());
        }

        loadSelectedProfessionTradesData();

        int bodyTop = profY + PROF_BAR_HEIGHT + 2;
        if (activeTab == Tab.FILTERS) {
            initFiltersTab(left, contentWidth, bodyTop);
        } else {
            initPossibleTradesTab(left, contentWidth, bodyTop);
        }
        refreshDirtyFlag();
    }

    private boolean showProfessionArrows() {
        return activeTab == Tab.POSSIBLE_TRADES || !openedFromMerchant;
    }

    private void initFiltersTab(int left, int contentWidth, int bodyTop) {
        int addWidth = Math.min(116, (contentWidth - GuiTheme.GAP) / 2);
        addRenderableWidget(Button.builder(
                Component.translatable("gui.easyautocycler.filters.add_compact"), button -> openFilterEditor(null))
            .pos(left, bodyTop).size(addWidth, GuiTheme.CONTROL_HEIGHT).build());

        matchModeButton = CycleButton.<Boolean>builder(value -> Component.translatable(value
                ? "gui.easyautocycler.filters.match_any_compact"
                : "gui.easyautocycler.filters.match_all_compact"))
            .withValues(true, false)
            .withInitialValue(currentMatchAny())
            .displayOnlyValue()
            .create(left + addWidth + GuiTheme.GAP, bodyTop,
                contentWidth - addWidth - GuiTheme.GAP, GuiTheme.CONTROL_HEIGHT, Component.empty(),
                (button, value) -> {
                    draftMatchAnyByProfession.put(currentProfessionKey(), value);
                    updateMatchModeTooltip();
                    refreshDirtyFlag();
                });
        addRenderableWidget(matchModeButton);
        updateMatchModeTooltip();

        int listY = bodyTop + GuiTheme.CONTROL_HEIGHT + 5;
        int footerTop = panel.bottom() - FOOTER_HEIGHT;
        int settingsTop = footerTop - SETTINGS_HEIGHT;
        filtersContainer = new ScrollableContainer(left, listY, contentWidth, Math.max(24, settingsTop - listY - 4));
        addRenderableWidget(filtersContainer);

        // Cycling speed & quit limit inputs
        int colW = (contentWidth - 16 - GuiTheme.GAP * 2) / 3;
        int inputY = settingsTop + 18;
        int inputX1 = left + 8;
        int inputX2 = inputX1 + colW + GuiTheme.GAP;
        int inputX3 = inputX2 + colW + GuiTheme.GAP;

        cycleDelayInput = createSettingInput(inputX1, inputY, colW,
            Component.translatable("gui.easyautocycler.config.cycle_delay"), cycleDelayValue,
            v -> {
                cycleDelayValue = v;
                cachedSpeedCaption = formatSpeedCaption(v);
                refreshDirtyFlag();
            });
        cycleDelayInput.setTooltip(Tooltip.create(Component.translatable("gui.easyautocycler.config.cycle_delay.tooltip")));

        quitSecondsInput = createSettingInput(inputX2, inputY, colW,
            Component.translatable("gui.easyautocycler.config.quit_seconds"), quitSecondsValue,
            v -> {
                quitSecondsValue = v;
                refreshDirtyFlag();
            });
        quitSecondsInput.setTooltip(Tooltip.create(Component.translatable("gui.easyautocycler.config.quit_seconds.tooltip")));

        maxCyclesInput = createSettingInput(inputX3, inputY, Math.max(50, left + contentWidth - 8 - inputX3),
            Component.translatable("gui.easyautocycler.config.max_cycles"), maxCyclesValue,
            v -> {
                maxCyclesValue = v;
                refreshDirtyFlag();
            });
        maxCyclesInput.setTooltip(Tooltip.create(Component.translatable("gui.easyautocycler.config.max_cycles.tooltip")));

        int footerY = footerTop + 5;
        int third = (contentWidth - GuiTheme.GAP * 2) / 3;
        addRenderableWidget(Button.builder(Component.translatable("gui.easyautocycler.config.save"), this::onSave)
            .pos(left, footerY).size(third, GuiTheme.CONTROL_HEIGHT).build());
        Button clearBtn = Button.builder(Component.translatable("gui.easyautocycler.config.clear_all"), this::onClear)
            .pos(left + third + GuiTheme.GAP, footerY).size(third, GuiTheme.CONTROL_HEIGHT).build();
        clearBtn.setTooltip(Tooltip.create(Component.translatable("gui.easyautocycler.config.clear_all.tooltip")));
        addRenderableWidget(clearBtn);
        addRenderableWidget(Button.builder(Component.translatable("gui.cancel"), button -> onClose())
            .pos(left + (third + GuiTheme.GAP) * 2, footerY).size(contentWidth - (third + GuiTheme.GAP) * 2,
                GuiTheme.CONTROL_HEIGHT).build());

        refreshFiltersList();
    }

    private void initPossibleTradesTab(int left, int contentWidth, int bodyTop) {
        // Row 1: Search + Gear Category filter
        int row1Y = bodyTop;
        int gearW = contentWidth < 400 ? Math.min(108, contentWidth / 3) : 116;
        int searchW = Math.max(80, contentWidth - gearW - GuiTheme.GAP);

        searchBox = new EditBox(font, left, row1Y, searchW, GuiTheme.CONTROL_HEIGHT,
            Component.translatable("gui.easyautocycler.trades.search"));
        searchBox.setHint(Component.translatable("gui.easyautocycler.trades.search_hint"));
        searchBox.setValue(searchQuery);
        searchBox.setResponder(val -> {
            searchQuery = val;
            applyFilterAndSort();
        });
        addRenderableWidget(searchBox);

        int gearX = left + searchW + GuiTheme.GAP;
        CycleButton<GearCategory> gearBtn = CycleButton.<GearCategory>builder(GearCategory::label)
            .withValues(GearCategory.values())
            .withInitialValue(gearFilter)
            .displayOnlyValue()
            .create(gearX, row1Y, contentWidth - searchW - GuiTheme.GAP, GuiTheme.CONTROL_HEIGHT, Component.empty(),
                (b, val) -> {
                    gearFilter = val;
                    applyFilterAndSort();
                });
        gearBtn.setTooltip(Tooltip.create(Component.translatable("gui.easyautocycler.trades.gear.tooltip")));
        addRenderableWidget(gearBtn);

        // Row 2: Max-Level Books toggle + Tier + Sort
        int row2Y = row1Y + GuiTheme.CONTROL_HEIGHT + 4;
        int availableW = contentWidth - GuiTheme.GAP * 2;
        int booksW = availableW * 38 / 100;
        int tierW = availableW * 30 / 100;

        CycleButton<Boolean> maxBooksBtn = CycleButton.<Boolean>builder(val -> Component.translatable(
                val ? "gui.easyautocycler.trades.books.max_only" : "gui.easyautocycler.trades.books.all"))
            .withValues(false, true)
            .withInitialValue(maxLevelBooksOnly)
            .displayOnlyValue()
            .create(left, row2Y, booksW, GuiTheme.CONTROL_HEIGHT, Component.empty(),
                (b, val) -> {
                    maxLevelBooksOnly = val;
                    applyFilterAndSort();
                });
        maxBooksBtn.setTooltip(Tooltip.create(Component.translatable("gui.easyautocycler.trades.books.max_only.tooltip")));
        addRenderableWidget(maxBooksBtn);

        int tierX = left + booksW + GuiTheme.GAP;
        CycleButton<Integer> tierBtn = CycleButton.<Integer>builder(tier -> tier == 0
                ? Component.translatable("gui.easyautocycler.trades.tier.all")
                : Component.translatable(tier == 1
                    ? "gui.easyautocycler.trades.tier.one"
                    : "gui.easyautocycler.trades.tier.n", tier))
            .withValues(0, 1, 2, 3, 4, 5)
            .withInitialValue(tierFilter)
            .displayOnlyValue()
            .create(tierX, row2Y, tierW, GuiTheme.CONTROL_HEIGHT, Component.empty(),
                (b, val) -> {
                    tierFilter = val;
                    applyFilterAndSort();
                });
        addRenderableWidget(tierBtn);

        int sortX = tierX + tierW + GuiTheme.GAP;
        CycleButton<SortMode> sortBtn = CycleButton.<SortMode>builder(SortMode::label)
            .withValues(SortMode.values())
            .withInitialValue(sortMode)
            .displayOnlyValue()
            .create(sortX, row2Y, Math.max(60, left + contentWidth - sortX), GuiTheme.CONTROL_HEIGHT, Component.empty(),
                (b, val) -> {
                    sortMode = val;
                    applyFilterAndSort();
                });
        addRenderableWidget(sortBtn);

        // Row 3 (18px tall) is the Lowest Price Summary Banner
        int bannerY = row2Y + GuiTheme.CONTROL_HEIGHT + 4;
        int listY = bannerY + 18 + 4;
        int footerTop = panel.bottom() - FOOTER_HEIGHT;
        tradesContainer = new ScrollableContainer(left, listY, contentWidth, Math.max(54, footerTop - listY - 4));
        addRenderableWidget(tradesContainer);

        // Footer buttons
        int footerY = footerTop + 5;
        int half = (contentWidth - GuiTheme.GAP) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.easyautocycler.config.save"), this::onSave)
            .pos(left, footerY).size(half, GuiTheme.CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.easyautocycler.filters.back"), b -> switchTab(Tab.FILTERS))
            .pos(left + half + GuiTheme.GAP, footerY).size(contentWidth - half - GuiTheme.GAP, GuiTheme.CONTROL_HEIGHT).build());

        applyFilterAndSort();
    }

    private void switchTab(Tab target) {
        if (this.activeTab == target) return;
        this.activeTab = target;
        if (target == Tab.FILTERS && openedFromMerchant) {
            this.selectedChoiceIndex = this.initialChoiceIndex;
        }
        this.errorText = Component.empty();
        rebuildWidgets();
    }

    private EditBox createSettingInput(int x, int y, int w, Component label, String initial, Consumer<String> onChange) {
        EditBox box = new EditBox(font, x, y, w, 18, label);
        box.setMaxLength(8);
        box.setValue(initial);
        box.setResponder(v -> {
            errorText = Component.empty();
            onChange.accept(v);
        });
        addRenderableWidget(box);
        return box;
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        if (panel == null) return;

        GuiTheme.panel(graphics, panel.x(), panel.y(), panel.right(), panel.bottom());
        if (activeTab == Tab.FILTERS) {
            int footerTop = panel.bottom() - FOOTER_HEIGHT;
            int settingsTop = footerTop - SETTINGS_HEIGHT;
            GuiTheme.section(graphics, panel.innerLeft(), settingsTop, panel.innerRight(), footerTop - 4);
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        pendingTooltipStack = null;
        pendingCustomTooltip = null;

        int left = panel.innerLeft();
        int contentWidth = panel.innerWidth();

        super.render(graphics, mouseX, mouseY, partialTick);

        // Active tab accent underline
        Button activeBtn = activeTab == Tab.FILTERS ? filtersTabButton : tradesTabButton;
        if (activeBtn != null) {
            graphics.fill(activeBtn.getX(), activeBtn.getY() + activeBtn.getHeight() - 2,
                activeBtn.getX() + activeBtn.getWidth(), activeBtn.getY() + activeBtn.getHeight(), GuiTheme.ACCENT);
        }

        // Header title & subtitle
        boolean dirty = cachedDirty;
        Component renderedTitle = dirty
            ? title.copy().append(Component.literal(" *").withStyle(ChatFormatting.GOLD))
            : title;
        graphics.drawString(font, renderedTitle, left, panel.y() + 8, GuiTheme.TEXT, false);

        Component subtitle;
        int subtitleColor;
        if (!errorText.getString().isEmpty()) {
            subtitle = errorText;
            subtitleColor = GuiTheme.DANGER;
        } else if (statusExpiresMs > System.currentTimeMillis() && !statusBanner.getString().isEmpty()) {
            subtitle = statusBanner;
            subtitleColor = GuiTheme.ACCENT;
        } else if (dirty) {
            subtitle = Component.translatable("gui.easyautocycler.config.unsaved");
            subtitleColor = GuiTheme.WARNING;
        } else if (activeTab == Tab.POSSIBLE_TRADES) {
            subtitle = Component.translatable("gui.easyautocycler.trades.subtitle");
            subtitleColor = GuiTheme.MUTED;
        } else {
            subtitle = Component.translatable("gui.easyautocycler.config.summary_profession",
                selectedProfessionName(), currentFilters().size());
            subtitleColor = GuiTheme.MUTED;
        }
        FormattedCharSequence clippedSubtitle = Language.getInstance().getVisualOrder(
            font.substrByWidth(subtitle, contentWidth));
        graphics.drawString(font, clippedSubtitle, left, panel.y() + 20, subtitleColor, false);

        // Profession Header center banner
        int profY = panel.y() + HEADER_HEIGHT + TAB_BAR_HEIGHT + 2;
        int inset = showProfessionArrows() ? 26 : 0;
        int labelX = left + inset;
        int labelW = contentWidth - inset * 2;
        GuiTheme.section(graphics, labelX, profY, labelX + labelW, profY + GuiTheme.CONTROL_HEIGHT);
        String profName = selectedProfessionName();
        Component profLabel = activeTab == Tab.FILTERS
            ? Component.literal(profName + "  (" + currentFilters().size() + " filters)")
            : Component.literal(profName + "  (" + filteredTrades.size() + " / " + allTrades.size() + ")");
        graphics.drawCenteredString(font, profLabel, labelX + labelW / 2, profY + 6, GuiTheme.TEXT);

        if (activeTab == Tab.FILTERS) {
            renderFiltersTabOverlay(graphics);
        } else {
            renderPossibleTradesTabOverlay(graphics, left, contentWidth);
        }

        if (pendingCustomTooltip != null && !pendingCustomTooltip.isEmpty()) {
            graphics.renderComponentTooltip(font, pendingCustomTooltip, pendingTooltipX, pendingTooltipY);
        } else if (pendingTooltipStack != null && !pendingTooltipStack.isEmpty()) {
            graphics.renderTooltip(font, pendingTooltipStack, pendingTooltipX, pendingTooltipY);
        }
        graphics.flush();
    }

    private void renderFiltersTabOverlay(GuiGraphics graphics) {
        if (cycleDelayInput != null) {
            graphics.drawString(font,
                Component.translatable("gui.easyautocycler.config.cycle_delay_label", cachedSpeedCaption),
                cycleDelayInput.getX(), cycleDelayInput.getY() - 10, GuiTheme.MUTED, false);
        }
        if (quitSecondsInput != null) {
            graphics.drawString(font, Component.translatable("gui.easyautocycler.config.quit_seconds"),
                quitSecondsInput.getX(), quitSecondsInput.getY() - 10, GuiTheme.MUTED, false);
        }
        if (maxCyclesInput != null) {
            graphics.drawString(font, Component.translatable("gui.easyautocycler.config.max_cycles"),
                maxCyclesInput.getX(), maxCyclesInput.getY() - 10, GuiTheme.MUTED, false);
        }

        if (currentFilters().isEmpty() && filtersContainer != null) {
            int centerX = filtersContainer.getX() + filtersContainer.getWidth() / 2;
            int centerY = filtersContainer.getY() + filtersContainer.getHeight() / 2;
            graphics.drawCenteredString(font,
                Component.translatable("gui.easyautocycler.filters.empty_profession_title", selectedProfessionName()),
                centerX, centerY - 10, GuiTheme.TEXT);
            graphics.drawCenteredString(font, Component.translatable("gui.easyautocycler.filters.empty_hint"),
                centerX, centerY + 5, GuiTheme.MUTED);
        }
    }

    private void renderPossibleTradesTabOverlay(GuiGraphics graphics, int left, int contentWidth) {
        int bodyTop = panel.y() + HEADER_HEIGHT + TAB_BAR_HEIGHT + 2 + PROF_BAR_HEIGHT + 2;
        int bannerY = bodyTop + (GuiTheme.CONTROL_HEIGHT + 4) * 2;
        GuiTheme.section(graphics, left, bannerY, left + contentWidth, bannerY + 18);
        if (cachedLowestBanner != null) {
            graphics.drawString(font, cachedLowestBanner, left + 6, bannerY + 5, GuiTheme.TEXT, false);
        } else {
            graphics.drawString(font, Component.translatable("gui.easyautocycler.trades.empty"), left + 6, bannerY + 5, GuiTheme.MUTED, false);
        }

        if (filteredTrades.isEmpty() && tradesContainer != null) {
            int cx = tradesContainer.getX() + tradesContainer.getWidth() / 2;
            int cy = tradesContainer.getY() + tradesContainer.getHeight() / 2;
            graphics.drawCenteredString(font, Component.translatable("gui.easyautocycler.trades.empty"), cx, cy - 5, GuiTheme.MUTED);
        }
    }

    private String formatSpeedCaption(String raw) {
        try {
            int ticks = Integer.parseInt(raw.trim());
            if (ticks <= 0) return "Max";
            double perSec = 20.0 / ticks;
            return perSec >= 10 ? String.format("%.0f/s", perSec) : String.format("%.1f/s", perSec);
        } catch (NumberFormatException ignored) {
            return "?";
        }
    }

    private void onSave(Button ignored) {
        errorText = Component.empty();
        Integer delay = parseSetting(cycleDelayValue, 0, 200, "gui.easyautocycler.config.error.invalid_delay");
        if (delay == null) {
            switchTab(Tab.FILTERS);
            return;
        }
        Integer quitSec = parseSetting(quitSecondsValue, 0, 86400, "gui.easyautocycler.config.error.invalid_quit");
        if (quitSec == null) {
            switchTab(Tab.FILTERS);
            return;
        }
        Integer maxCyc = parseSetting(maxCyclesValue, 0, 1_000_000, "gui.easyautocycler.config.error.invalid_max_cycles");
        if (maxCyc == null) {
            switchTab(Tab.FILTERS);
            return;
        }

        AutomationManager.INSTANCE.applyClientSettings(delay, quitSec, maxCyc);
        AutomationManager.INSTANCE.setAllProfessionProfiles(draftFiltersByProfession, draftMatchAnyByProfession);
        sendMessageToPlayer(Component.translatable("gui.easyautocycler.config.saved").withStyle(ChatFormatting.GREEN));
        onClose();
    }

    @Nullable
    private Integer parseSetting(String raw, int min, int max, String errorKey) {
        String trimmed = raw == null ? "" : raw.trim();
        if (trimmed.isEmpty()) return min;
        try {
            int val = Integer.parseInt(trimmed);
            if (val >= min && val <= max) return val;
        } catch (NumberFormatException ignored) {}
        errorText = Component.translatable(errorKey, trimmed).withStyle(ChatFormatting.RED);
        return null;
    }

    private void onClear(Button ignored) {
        currentFilters().clear();
        draftMatchAnyByProfession.put(currentProfessionKey(), true);
        if (matchModeButton != null) matchModeButton.setValue(true);
        updateMatchModeTooltip();
        refreshFiltersList();
        updateFiltersTabLabel();
        refreshDirtyFlag();
    }

    private void openFilterEditor(@Nullable FilterEntry filterToEdit) {
        List<FilterEntry> activeFilters = currentFilters();
        String profName = selectedProfessionName();
        if (filterToEdit == null) {
            FilterEntry newFilter = new FilterEntry();
            Minecraft.getInstance().setScreen(new FilterEditorScreen(this, newFilter, ignored -> {
                activeFilters.add(newFilter);
                refreshFiltersList();
                updateFiltersTabLabel();
                refreshDirtyFlag();
            }, profName, allTrades));
            return;
        }

        int index = activeFilters.indexOf(filterToEdit);
        if (index >= 0) {
            FilterEntry copy = new FilterEntry(filterToEdit);
            Minecraft.getInstance().setScreen(new FilterEditorScreen(this, copy, ignored -> {
                activeFilters.set(index, copy);
                refreshFiltersList();
                refreshDirtyFlag();
            }, profName, allTrades));
        }
    }

    private void refreshFiltersList() {
        if (filtersContainer == null) return;
        int prevScroll = filtersContainer.getScrollOffset();
        filtersContainer.clearWidgets();
        int usableWidth = filtersContainer.getWidth() - 10;
        List<FilterEntry> activeFilters = currentFilters();
        String profName = selectedProfessionName();

        for (int index = 0; index < activeFilters.size(); index++) {
            FilterEntry filter = activeFilters.get(index);
            int x = filtersContainer.getX() + 5;
            int y = filtersContainer.getY() + 5 + index * FILTER_ROW_HEIGHT;

            CycleButton<Boolean> toggle = CycleButton.<Boolean>builder(value -> Component.literal(value ? "ON" : "OFF")
                    .withStyle(value ? ChatFormatting.GREEN : ChatFormatting.GRAY))
                .withValues(true, false).withInitialValue(filter.isEnabled()).displayOnlyValue()
                .create(x + 5, y + 7, 38, 20, Component.translatable("gui.easyautocycler.filters.enabled"),
                    (button, value) -> {
                        filter.setEnabled(value);
                        refreshDirtyFlag();
                    });

            Component rowLabel = filter.getDisplayName();
            Component rowTooltip = null;
            if (!allTrades.isEmpty()) {
                VillagerTradeAnalyzer.PriceCheckResult res = VillagerTradeAnalyzer.checkFilterPrice(
                    allTrades, filter.getItemId(), filter.getEnchantmentId(),
                    filter.getEnchantmentLevel(), filter.getPaymentItemId(), filter.isAnyPaymentItem());
                if (!res.tradeOffered()) {
                    rowLabel = Component.literal("⚠ ").withStyle(ChatFormatting.YELLOW).append(rowLabel);
                    rowTooltip = Component.translatable("gui.easyautocycler.filter.warn.not_offered", profName);
                } else if (filter.getEnchantmentId() != null && !res.enchantLevelAchievable()) {
                    rowLabel = Component.literal("⚠ ").withStyle(ChatFormatting.YELLOW).append(rowLabel);
                    rowTooltip = Component.translatable("gui.easyautocycler.filter.warn.level_unachievable",
                        profName, res.maxAchievableEnchantLevel());
                } else if (filter.getMaxPrice() < res.minPossiblePrice()) {
                    rowLabel = Component.literal("⚠ ").withStyle(ChatFormatting.YELLOW).append(rowLabel);
                    rowTooltip = Component.translatable("gui.easyautocycler.filter.warn.below_min_price",
                        filter.getMaxPrice(), res.minPossiblePrice(), res.paymentUnit());
                }
            }

            int deleteWidth = 24;
            int editX = x + 48;
            Button edit = Button.builder(rowLabel, button -> openFilterEditor(filter))
                .pos(editX, y + 3).size(usableWidth - 48 - deleteWidth - 8, 26).build();
            if (rowTooltip != null) {
                edit.setTooltip(Tooltip.create(rowTooltip));
            }
            Button delete = Button.builder(Component.literal("×").withStyle(ChatFormatting.RED), button -> {
                activeFilters.remove(filter);
                refreshFiltersList();
                updateFiltersTabLabel();
                refreshDirtyFlag();
            }).pos(x + usableWidth - deleteWidth, y + 6).size(deleteWidth, 20).build();

            filtersContainer.addWidget(toggle);
            filtersContainer.addWidget(edit);
            filtersContainer.addWidget(delete);
        }
        filtersContainer.setScrollOffset(prevScroll);
    }

    private void updateFiltersTabLabel() {
        if (filtersTabButton != null) {
            filtersTabButton.setMessage(Component.translatable("gui.easyautocycler.tab.filters", currentFilters().size()));
        }
    }

    private String currentProfessionKey() {
        VillagerProfession prof = professionChoices.isEmpty() ? null : professionChoices.get(selectedChoiceIndex);
        return VillagerContextTracker.professionKey(prof, prof == null);
    }

    private String selectedProfessionName() {
        VillagerProfession prof = professionChoices.isEmpty() ? null : professionChoices.get(selectedChoiceIndex);
        return VillagerContextTracker.formatProfessionName(prof, prof == null);
    }

    private List<FilterEntry> currentFilters() {
        return draftFiltersByProfession.computeIfAbsent(currentProfessionKey(), k -> new ArrayList<>());
    }

    private boolean currentMatchAny() {
        return draftMatchAnyByProfession.getOrDefault(currentProfessionKey(), true);
    }

    private void switchProfession(int delta) {
        if (professionChoices.isEmpty()) return;
        selectedChoiceIndex = (selectedChoiceIndex + delta + professionChoices.size()) % professionChoices.size();
        loadSelectedProfessionTradesData();
        updateFiltersTabLabel();
        if (activeTab == Tab.FILTERS) {
            if (matchModeButton != null) {
                matchModeButton.setValue(currentMatchAny());
                updateMatchModeTooltip();
            }
            refreshFiltersList();
        } else {
            applyFilterAndSort();
        }
    }

    private void loadSelectedProfessionTradesData() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            allTrades = List.of();
        } else {
            VillagerProfession prof = professionChoices.get(selectedChoiceIndex);
            if (prof == null) {
                allTrades = VillagerTradeAnalyzer.analyzeWanderingTrader(mc.level);
            } else {
                allTrades = VillagerTradeAnalyzer.analyzeProfession(prof, villagerType, mc.level);
            }
        }
    }

    private void loadSelectedProfessionTrades() {
        loadSelectedProfessionTradesData();
        applyFilterAndSort();
    }

    private void applyFilterAndSort() {
        String lower = searchQuery == null ? "" : searchQuery.trim().toLowerCase(Locale.ROOT);
        List<PossibleTradeEntry> list = new ArrayList<>();
        for (PossibleTradeEntry entry : allTrades) {
            if (tierFilter > 0 && entry.getTier() != tierFilter) continue;
            if (maxLevelBooksOnly && !entry.isMaxLevelEnchantment()) continue;
            if (!entry.matchesGear(gearFilter)) continue;
            if (!entry.matchesSearch(lower)) continue;
            list.add(entry);
        }

        Comparator<PossibleTradeEntry> comparator = switch (sortMode) {
            case BY_LEVEL -> Comparator.comparingInt(PossibleTradeEntry::getTier)
                .thenComparingInt(PossibleTradeEntry::getMinCostA)
                .thenComparing(PossibleTradeEntry::getDisplayName, String.CASE_INSENSITIVE_ORDER);
            case LOWEST_PRICE -> Comparator.comparingInt(PossibleTradeEntry::getMinCostA)
                .thenComparingInt(PossibleTradeEntry::getTier)
                .thenComparing(PossibleTradeEntry::getDisplayName, String.CASE_INSENSITIVE_ORDER);
            case NAME -> Comparator.comparing(PossibleTradeEntry::getDisplayName, String.CASE_INSENSITIVE_ORDER)
                .thenComparingInt(PossibleTradeEntry::getTier);
            case BY_GEAR -> Comparator.comparingInt(PossibleTradeEntry::getPrimaryGearSortOrder)
                .thenComparingInt(PossibleTradeEntry::getTier)
                .thenComparingInt(PossibleTradeEntry::getMinCostA)
                .thenComparing(PossibleTradeEntry::getDisplayName, String.CASE_INSENSITIVE_ORDER);
        };
        list.sort(comparator);
        filteredTrades = list;
        rebuildLowestBanner();
        rebuildTradeRows();
    }

    private void rebuildLowestBanner() {
        PossibleTradeEntry lowest = findLowestPriceMatch();
        if (lowest == null || panel == null) {
            cachedLowestBanner = null;
            return;
        }
        String costName = lowest.isEmeraldCost() ? "emeralds" : lowest.getCostAStack().getHoverName().getString();
        Component summary = Component.empty()
            .append(Component.literal("Lowest Price: ").withStyle(ChatFormatting.GOLD))
            .append(Component.literal(font.plainSubstrByWidth(lowest.getDisplayName(), 165)).withStyle(ChatFormatting.WHITE))
            .append(Component.literal(" — ").withStyle(ChatFormatting.DARK_GRAY))
            .append(Component.literal(lowest.getMinCostA() + " " + costName).withStyle(ChatFormatting.GREEN))
            .append(Component.literal(" (" + lowest.formatPriceRange() + ") [Lv." + lowest.getTier() + "]").withStyle(ChatFormatting.GRAY));
        cachedLowestBanner = Language.getInstance().getVisualOrder(
            font.substrByWidth(summary, Math.max(40, panel.innerWidth() - 12)));
    }

    private void rebuildTradeRows() {
        if (tradesContainer == null) return;
        tradesContainer.clearWidgets();
        int usableWidth = tradesContainer.getWidth() - 10;
        for (int i = 0; i < filteredTrades.size(); i++) {
            PossibleTradeEntry entry = filteredTrades.get(i);
            int x = tradesContainer.getX() + 3;
            int y = tradesContainer.getY() + 3 + i * TRADE_ROW_HEIGHT;
            tradesContainer.addWidget(new TradeRowWidget(x, y, usableWidth, TRADE_ROW_HEIGHT - 4, entry));
        }
    }

    private void addLowestPriceFilter(PossibleTradeEntry entry) {
        FilterEntry filter = entry.toLowestPriceFilter();
        addSavedFilterAndSync(filter);
        statusBanner = Component.translatable("gui.easyautocycler.trades.added_filter",
            entry.getDisplayName(), entry.getMinCostA()).withStyle(ChatFormatting.GREEN);
        statusExpiresMs = System.currentTimeMillis() + 4000L;
        if (minecraft != null && minecraft.getSoundManager() != null) {
            minecraft.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.UI_BUTTON_CLICK, 1.0F));
        }
    }

    private void editFilterFromTrade(PossibleTradeEntry entry) {
        FilterEntry draft = entry.toLowestPriceFilter();
        Minecraft.getInstance().setScreen(new FilterEditorScreen(this, draft, ignored -> {
            addSavedFilterAndSync(draft);
            statusBanner = Component.translatable("gui.easyautocycler.trades.added_filter",
                entry.getDisplayName(), draft.getMaxPrice()).withStyle(ChatFormatting.GREEN);
            statusExpiresMs = System.currentTimeMillis() + 4000L;
        }, selectedProfessionName(), allTrades));
    }

    private void addSavedFilterAndSync(FilterEntry filter) {
        String key = currentProfessionKey();
        AutomationManager.INSTANCE.addFilterAndSave(key, filter);
        List<FilterEntry> draftList = draftFiltersByProfession.computeIfAbsent(key, k -> new ArrayList<>());
        if (draftList.stream().noneMatch(existing -> sameFilter(existing, filter))) {
            draftList.add(new FilterEntry(filter));
        }
        List<FilterEntry> origList = originalFiltersByProfession.computeIfAbsent(key, k -> new ArrayList<>());
        if (origList.stream().noneMatch(existing -> sameFilter(existing, filter))) {
            origList.add(new FilterEntry(filter));
        }
        updateFiltersTabLabel();
        refreshDirtyFlag();
    }

    private void refreshDirtyFlag() {
        this.cachedDirty = hasUnsavedChanges();
    }

    @Nullable
    private PossibleTradeEntry findLowestPriceMatch() {
        PossibleTradeEntry best = null;
        for (PossibleTradeEntry entry : filteredTrades) {
            if (best == null || entry.getMinCostA() < best.getMinCostA()) {
                best = entry;
            }
        }
        return best;
    }

    private void sendMessageToPlayer(Component message) {
        if (minecraft != null && minecraft.player != null) minecraft.player.sendSystemMessage(message);
    }

    private static void copyProfileMap(Map<String, List<FilterEntry>> source, Map<String, List<FilterEntry>> dest) {
        dest.clear();
        for (Map.Entry<String, List<FilterEntry>> e : source.entrySet()) {
            List<FilterEntry> list = new ArrayList<>(e.getValue().size());
            for (FilterEntry f : e.getValue()) {
                list.add(new FilterEntry(f));
            }
            dest.put(e.getKey(), list);
        }
    }

    private void updateMatchModeTooltip() {
        if (matchModeButton != null) {
            matchModeButton.setTooltip(Tooltip.create(Component.translatable(currentMatchAny()
                ? "gui.easyautocycler.filters.match_any.tooltip"
                : "gui.easyautocycler.filters.match_all.tooltip")));
        }
    }

    private boolean hasUnsavedChanges() {
        if (!Objects.equals(cycleDelayValue, originalCycleDelay)
                || !Objects.equals(quitSecondsValue, originalQuitSeconds)
                || !Objects.equals(maxCyclesValue, originalMaxCycles)) {
            return true;
        }
        Set<String> keys = new LinkedHashSet<>();
        keys.addAll(draftFiltersByProfession.keySet());
        keys.addAll(originalFiltersByProfession.keySet());
        keys.addAll(draftMatchAnyByProfession.keySet());
        keys.addAll(originalMatchAnyByProfession.keySet());

        for (String key : keys) {
            boolean draftMatch = draftMatchAnyByProfession.getOrDefault(key, true);
            boolean origMatch = originalMatchAnyByProfession.getOrDefault(key, true);
            if (draftMatch != origMatch) return true;

            List<FilterEntry> draftList = draftFiltersByProfession.getOrDefault(key, List.of());
            List<FilterEntry> origList = originalFiltersByProfession.getOrDefault(key, List.of());
            if (draftList.size() != origList.size()) return true;
            for (int index = 0; index < draftList.size(); index++) {
                if (!sameFilter(draftList.get(index), origList.get(index))) return true;
            }
        }
        return false;
    }

    private static boolean sameFilter(FilterEntry left, FilterEntry right) {
        return left.isEnabled() == right.isEnabled()
            && Objects.equals(left.getItemId(), right.getItemId())
            && left.getMinCount() == right.getMinCount()
            && Objects.equals(left.getEnchantmentId(), right.getEnchantmentId())
            && left.getEnchantmentLevel() == right.getEnchantmentLevel()
            && Objects.equals(left.getPaymentItemId(), right.getPaymentItemId())
            && left.isAnyPaymentItem() == right.isAnyPaymentItem()
            && left.getMaxPrice() == right.getMaxPrice();
    }

    @Override
    public void onClose() {
        if (minecraft != null) minecraft.setScreen(previousScreen);
    }

    @Nullable
    public GuiLayout.Bounds getPanelBounds() {
        return panel;
    }

    @Nullable
    public MerchantScreen getOriginMerchantScreen() {
        return previousScreen instanceof MerchantScreen ms ? ms : null;
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    private final class TradeRowWidget extends AbstractWidget {
        private final PossibleTradeEntry entry;
        private final ItemStack displayCostA;
        private final int costAX;
        private final int costBX;
        private final int resultX;
        private final int textX;
        private final String clippedTitle;
        private final FormattedCharSequence clippedLowestPrice;
        private final int addBtnX;
        private final int addBtnW = 38;
        private final int editBtnX;
        private final int editBtnW = 32;
        private final int btnYOffset = 6;
        private final int btnH = 20;
        @Nullable private List<Component> cachedRandomEnchantTooltip;

        TradeRowWidget(int x, int y, int width, int height, PossibleTradeEntry entry) {
            super(x, y, width, height, Component.literal(entry.getDisplayName()));
            this.entry = entry;
            this.editBtnX = x + width - editBtnW - 4;
            this.addBtnX = editBtnX - addBtnW - 4;

            this.displayCostA = entry.getCostAStack().copy();
            this.displayCostA.setCount(Math.max(1, entry.getMinCostA()));

            this.costAX = x + 26;
            int nextX = costAX + 18;
            boolean hasCostB = !entry.getCostBStack().isEmpty();
            this.costBX = hasCostB ? nextX : -1;
            if (hasCostB) {
                nextX += 18;
            }
            this.resultX = nextX + 11;
            this.textX = resultX + 22;

            int maxTextW = Math.max(40, addBtnX - textX - 6);
            String titleStr = entry.getDisplayName() + entry.formatResultCountRange();
            this.clippedTitle = font.plainSubstrByWidth(titleStr, maxTextW);
            this.clippedLowestPrice = Language.getInstance().getVisualOrder(
                font.substrByWidth(entry.getLowestPriceComponent(), maxTextW));
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
            boolean hovered = isHovered();
            GuiTheme.card(graphics, getX(), getY(), getX() + width, getY() + height, hovered, true);

            int badgeX = getX() + 7;
            int badgeY = getY() + 11;
            int badgeColor = entry.isCyclable() ? GuiTheme.ACCENT : GuiTheme.WARNING;
            graphics.drawString(font, "L" + entry.getTier(), badgeX, badgeY, badgeColor, false);

            int iconY = getY() + 8;
            renderItemWithCount(graphics, displayCostA, costAX, iconY);

            ItemStack costB = entry.getCostBStack();
            if (costBX >= 0) {
                renderItemWithCount(graphics, costB, costBX, iconY);
            }

            graphics.drawString(font, "→", resultX - 10, getY() + 12, GuiTheme.MUTED, false);
            renderItemWithCount(graphics, entry.getResultStack(), resultX, iconY);

            graphics.drawString(font, clippedTitle, textX, getY() + 5, GuiTheme.TEXT, false);
            graphics.drawString(font, clippedLowestPrice, textX, getY() + 17, GuiTheme.MUTED, false);

            int btnY = getY() + btnYOffset;
            boolean addHover = isInside(mouseX, mouseY, addBtnX, btnY, addBtnW, btnH);
            boolean editHover = isInside(mouseX, mouseY, editBtnX, btnY, editBtnW, btnH);
            drawMiniButton(graphics, addBtnX, btnY, addBtnW, btnH, "+ Min", addHover, GuiTheme.ACCENT_DIM);
            drawMiniButton(graphics, editBtnX, btnY, editBtnW, btnH, "Edit", editHover, GuiTheme.PANEL_ALT);

            if (hovered) {
                if (isInside(mouseX, mouseY, costAX, iconY, 16, 16)) {
                    recordTooltip(displayCostA);
                } else if (costBX >= 0 && isInside(mouseX, mouseY, costBX, iconY, 16, 16)) {
                    recordTooltip(costB);
                } else if (entry.hasPossibleRandomEnchants() && mouseX < addBtnX) {
                    recordCustomTooltip(getRandomEnchantTooltip());
                } else if (mouseX >= resultX && mouseX < addBtnX) {
                    recordTooltip(entry.getResultStack());
                }
            }
        }

        private List<Component> getRandomEnchantTooltip() {
            if (cachedRandomEnchantTooltip != null) {
                return cachedRandomEnchantTooltip;
            }
            List<Component> lines = new ArrayList<>();
            lines.add(entry.getResultStack().getHoverName().copy().withStyle(ChatFormatting.AQUA));
            lines.add(Component.literal("Emerald cost: " + entry.formatPriceRange() + " (Lv. 5-19 enchants)")
                .withStyle(ChatFormatting.GRAY));
            lines.add(Component.literal("Possible Random Enchants:").withStyle(ChatFormatting.GOLD));
            for (PossibleTradeEntry.RandomEnchantOption opt : entry.getPossibleRandomEnchants()) {
                String lvlText = opt.minLevel() == opt.maxLevel()
                    ? "Lv." + opt.minLevel()
                    : "Lv." + opt.minLevel() + "-" + opt.maxLevel();
                lines.add(Component.empty()
                    .append(Component.literal(" • ").withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal(opt.displayName() + " ").withStyle(ChatFormatting.WHITE))
                    .append(Component.literal(lvlText).withStyle(ChatFormatting.YELLOW))
                    .append(Component.literal(" (min " + opt.minEmeraldCost() + " em)").withStyle(ChatFormatting.GREEN)));
            }
            cachedRandomEnchantTooltip = List.copyOf(lines);
            return cachedRandomEnchantTooltip;
        }

        private void renderItemWithCount(GuiGraphics graphics, ItemStack stack, int x, int y) {
            if (stack.isEmpty()) return;
            graphics.renderItem(stack, x, y);
            graphics.renderItemDecorations(font, stack, x, y);
        }

        private void drawMiniButton(GuiGraphics graphics, int x, int y, int w, int h, String label, boolean hovered, int baseColor) {
            int bg = hovered ? GuiTheme.ACCENT : baseColor;
            graphics.fill(x, y, x + w, y + h, bg);
            GuiTheme.outline(graphics, x, y, x + w, y + h, hovered ? GuiTheme.TEXT : GuiTheme.BORDER);
            graphics.drawCenteredString(font, label, x + w / 2, y + 6, GuiTheme.TEXT);
        }

        private void recordTooltip(ItemStack stack) {
            int screenY = (int) (Minecraft.getInstance().mouseHandler.ypos()
                * Minecraft.getInstance().getWindow().getGuiScaledHeight()
                / Math.max(1, Minecraft.getInstance().getWindow().getScreenHeight()));
            int screenX = (int) (Minecraft.getInstance().mouseHandler.xpos()
                * Minecraft.getInstance().getWindow().getGuiScaledWidth()
                / Math.max(1, Minecraft.getInstance().getWindow().getScreenWidth()));
            if (tradesContainer != null && screenY >= tradesContainer.getY() && screenY <= tradesContainer.getY() + tradesContainer.getHeight()) {
                pendingTooltipStack = stack;
                pendingTooltipX = screenX;
                pendingTooltipY = screenY;
            }
        }

        private void recordCustomTooltip(List<Component> lines) {
            int screenY = (int) (Minecraft.getInstance().mouseHandler.ypos()
                * Minecraft.getInstance().getWindow().getGuiScaledHeight()
                / Math.max(1, Minecraft.getInstance().getWindow().getScreenHeight()));
            int screenX = (int) (Minecraft.getInstance().mouseHandler.xpos()
                * Minecraft.getInstance().getWindow().getGuiScaledWidth()
                / Math.max(1, Minecraft.getInstance().getWindow().getScreenWidth()));
            if (tradesContainer != null && screenY >= tradesContainer.getY() && screenY <= tradesContainer.getY() + tradesContainer.getHeight()) {
                pendingCustomTooltip = lines;
                pendingTooltipX = screenX;
                pendingTooltipY = screenY;
            }
        }

        private boolean isInside(double mx, double my, int x, int y, int w, int h) {
            return mx >= x && mx < x + w && my >= y && my < y + h;
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0) return false;
            int btnY = getY() + btnYOffset;
            if (isInside(mouseX, mouseY, addBtnX, btnY, addBtnW, btnH)) {
                addLowestPriceFilter(entry);
                return true;
            }
            if (isInside(mouseX, mouseY, editBtnX, btnY, editBtnW, btnH)) {
                editFilterFromTrade(entry);
                return true;
            }
            return false;
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narrationOutput) {
            defaultButtonNarrationText(narrationOutput);
        }
    }
}
