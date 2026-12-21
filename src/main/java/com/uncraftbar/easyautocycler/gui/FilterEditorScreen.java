package com.uncraftbar.easyautocycler.gui;

import com.uncraftbar.easyautocycler.filter.FilterEntry;
import com.uncraftbar.easyautocycler.trade.PossibleTradeEntry;
import com.uncraftbar.easyautocycler.trade.VillagerTradeAnalyzer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.ItemEnchantments;
import net.neoforged.fml.ModList;
import org.jetbrains.annotations.Nullable;

import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.Consumer;

/** Compact two-column editor for one trade filter, scoped to the selected villager profession. */
public class FilterEditorScreen extends Screen {
    private static final int HEADER_HEIGHT = 40;
    private static final int FIELD_HEIGHT = 20;
    private static final int FIELD_STEP = 39;
    private static final int FOOTER_HEIGHT = 34;

    @Nullable private final Screen previousScreen;
    private final FilterEntry filter;
    private final Consumer<Integer> onSave;
    @Nullable private final String professionName;
    private final List<PossibleTradeEntry> professionTrades;
    private final boolean showEnchantmentFields;

    private GuiLayout.Bounds panel;
    @Nullable private SuggestingEditBox enchantmentIdInput;
    @Nullable private EditBox enchantmentLevelInput;
    private SuggestingEditBox itemIdInput;
    private EditBox minCountInput;
    private SuggestingEditBox paymentItemInput;
    private EditBox maxPriceInput;
    private CycleButton<Boolean> anyPaymentButton;
    private boolean anyPayment;
    private boolean initialAnyPayment;
    private Component statusText = Component.empty();
    private Component warningText = Component.empty();
    private int warningColor = GuiTheme.MUTED;
    private int warningY = 0;

    private final String initialEnchantmentId;
    private final String initialEnchantmentLevel;
    private final String initialItemId;
    private final String initialMinCount;
    private final String initialPaymentItem;
    private final String initialMaxPrice;

    private String draftEnchantmentId;
    private String draftEnchantmentLevel;
    private String draftItemId;
    private String draftMinCount;
    private String draftPaymentItem;
    private String draftMaxPrice;

    private List<String> enchantmentSuggestions = List.of();
    private List<String> itemSuggestions = List.of();
    private List<String> paymentSuggestions = List.of();

    public FilterEditorScreen(@Nullable Screen previousScreen, FilterEntry filter, Consumer<Integer> onSave) {
        this(previousScreen, filter, onSave, null, List.of());
    }

    public FilterEditorScreen(
        @Nullable Screen previousScreen,
        FilterEntry filter,
        Consumer<Integer> onSave,
        @Nullable String professionName,
        List<PossibleTradeEntry> professionTrades
    ) {
        super(Component.translatable("gui.easyautocycler.filter.title"));
        this.previousScreen = previousScreen;
        this.filter = filter;
        this.onSave = onSave;
        this.professionName = professionName;
        this.professionTrades = professionTrades == null ? List.of() : professionTrades;
        this.showEnchantmentFields = this.professionTrades.isEmpty()
            || VillagerTradeAnalyzer.professionSupportsEnchantments(this.professionTrades)
            || filter.getEnchantmentId() != null;

        this.initialEnchantmentId = idString(filter.getEnchantmentId());
        this.initialEnchantmentLevel = String.valueOf(filter.getEnchantmentLevel());
        this.initialItemId = idString(filter.getItemId());
        this.initialMinCount = String.valueOf(filter.getMinCount());
        this.initialPaymentItem = idString(filter.getPaymentItemId());
        this.initialMaxPrice = String.valueOf(filter.getMaxPrice());
        this.initialAnyPayment = filter.isAnyPaymentItem();

        this.draftEnchantmentId = initialEnchantmentId;
        this.draftEnchantmentLevel = initialEnchantmentLevel;
        this.draftItemId = initialItemId;
        this.draftMinCount = initialMinCount;
        this.draftPaymentItem = initialPaymentItem;
        this.draftMaxPrice = initialMaxPrice;
        this.anyPayment = initialAnyPayment;
    }

    @Override
    protected void init() {
        super.init();
        initSuggestions();
        int preferredHeight = showEnchantmentFields ? 268 : 226;
        panel = GuiLayout.panelWithRightReserve(
            width, height, 396, preferredHeight, ModList.get().isLoaded("jei"));

        int left = panel.innerLeft();
        int gap = 12;
        int columnWidth = (panel.innerWidth() - gap) / 2;
        int right = left + columnWidth + gap;
        int fieldStep = panel.height() < 240 ? 34 : FIELD_STEP;
        int firstY = panel.y() + HEADER_HEIGHT + (panel.height() < 240 ? 6 : 10);

        int row = 0;
        if (showEnchantmentFields) {
            enchantmentIdInput = suggesting(left, firstY, columnWidth,
                Component.translatable("gui.easyautocycler.filter.enchantment_id"), enchantmentSuggestions,
                draftEnchantmentId, v -> {
                    draftEnchantmentId = v;
                    updatePriceWarning();
                });
            enchantmentLevelInput = edit(right, firstY, columnWidth,
                Component.translatable("gui.easyautocycler.filter.enchantment_level"),
                draftEnchantmentLevel, v -> {
                    draftEnchantmentLevel = v;
                    updatePriceWarning();
                });
            row++;
        } else {
            enchantmentIdInput = null;
            enchantmentLevelInput = null;
        }

        int itemY = firstY + fieldStep * row;
        itemIdInput = suggesting(left, itemY, columnWidth,
            Component.translatable("gui.easyautocycler.filter.item_id"), itemSuggestions, draftItemId,
            v -> {
                draftItemId = v;
                refreshItemScopedEnchantments();
                updatePriceWarning();
            });
        minCountInput = edit(right, itemY, columnWidth,
            Component.translatable("gui.easyautocycler.filter.min_count"), draftMinCount,
            v -> {
                draftMinCount = v;
                updatePriceWarning();
            });
        row++;

        int payY = firstY + fieldStep * row;
        paymentItemInput = suggesting(left, payY, columnWidth,
            Component.translatable("gui.easyautocycler.filter.payment_item_short"), paymentSuggestions,
            draftPaymentItem, v -> {
                draftPaymentItem = v;
                updatePriceWarning();
            });
        maxPriceInput = edit(right, payY, columnWidth,
            Component.translatable("gui.easyautocycler.filter.max_price"), draftMaxPrice,
            v -> {
                draftMaxPrice = v;
                updatePriceWarning();
            });
        paymentItemInput.setTooltip(Tooltip.create(
            Component.translatable("gui.easyautocycler.filter.payment_item.tooltip")));

        int anyPayY = payY + FIELD_HEIGHT + 6;
        anyPaymentButton = CycleButton.<Boolean>builder(val -> Component.translatable(
                val ? "gui.easyautocycler.filter.any_payment_on" : "gui.easyautocycler.filter.any_payment_off"))
            .withValues(false, true)
            .withInitialValue(anyPayment)
            .displayOnlyValue()
            .create(left, anyPayY, panel.innerWidth(), GuiTheme.CONTROL_HEIGHT, Component.empty(),
                (button, value) -> {
                    anyPayment = value;
                    paymentItemInput.setEditable(!anyPayment);
                    paymentItemInput.active = !anyPayment;
                    updatePriceWarning();
                });
        addRenderableWidget(anyPaymentButton);
        paymentItemInput.setEditable(!anyPayment);
        paymentItemInput.active = !anyPayment;

        warningY = anyPayY + GuiTheme.CONTROL_HEIGHT + 5;

        int footerY = panel.bottom() - FOOTER_HEIGHT + 6;
        int buttonWidth = (panel.innerWidth() - gap) / 2;
        addRenderableWidget(Button.builder(Component.translatable("gui.easyautocycler.filter.save"), button -> saveFilter())
            .pos(left, footerY).size(buttonWidth, GuiTheme.CONTROL_HEIGHT).build());
        addRenderableWidget(Button.builder(Component.translatable("gui.easyautocycler.filter.cancel"), button -> onClose())
            .pos(left + buttonWidth + gap, footerY).size(buttonWidth, GuiTheme.CONTROL_HEIGHT).build());

        refreshItemScopedEnchantments();
        updatePriceWarning();
    }

    private SuggestingEditBox suggesting(
        int x, int y, int width, Component label, List<String> suggestions, String value, Consumer<String> onChange
    ) {
        SuggestingEditBox input = new SuggestingEditBox(font, x, y, width, FIELD_HEIGHT, label, suggestions, null);
        input.setMaxLength(256);
        input.setValue(value);
        input.setOnChangeListener(onChange);
        addRenderableWidget(input);
        return input;
    }

    private EditBox edit(int x, int y, int width, Component label, String value, Consumer<String> onChange) {
        EditBox input = new EditBox(font, x, y, width, FIELD_HEIGHT, label);
        input.setValue(value);
        input.setResponder(onChange);
        addRenderableWidget(input);
        return input;
    }

    private void initSuggestions() {
        if (!professionTrades.isEmpty()) {
            Set<String> items = new TreeSet<>();
            Set<String> payments = new TreeSet<>();
            Set<String> enchants = new TreeSet<>();
            for (PossibleTradeEntry entry : professionTrades) {
                items.add(entry.getResultItemId().toString());
                payments.add(entry.getCostAItemId().toString());
                if (entry.getCostBItemId() != null) {
                    payments.add(entry.getCostBItemId().toString());
                }
                if (entry.getEnchantmentId() != null) {
                    enchants.add(entry.getEnchantmentId().toString());
                }
                for (PossibleTradeEntry.RandomEnchantOption opt : entry.getPossibleRandomEnchants()) {
                    enchants.add(opt.id().toString());
                }
            }
            itemSuggestions = List.copyOf(items);
            paymentSuggestions = List.copyOf(payments);
            enchantmentSuggestions = List.copyOf(enchants);
            return;
        }

        if (minecraft == null || minecraft.level == null) return;
        try {
            enchantmentSuggestions = minecraft.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .keySet().stream().map(ResourceLocation::toString).sorted().toList();
            itemSuggestions = minecraft.level.registryAccess().registryOrThrow(Registries.ITEM)
                .keySet().stream().map(ResourceLocation::toString).sorted().toList();
            paymentSuggestions = itemSuggestions;
        } catch (RuntimeException ignored) {
            enchantmentSuggestions = List.of();
            itemSuggestions = List.of();
            paymentSuggestions = List.of();
        }
    }

    private void refreshItemScopedEnchantments() {
        if (enchantmentIdInput == null || itemIdInput == null || professionTrades.isEmpty()) return;
        ResourceLocation typedItem = parseItemSilent(itemIdInput.getValue());
        if (typedItem == null) {
            enchantmentIdInput.setSuggestions(enchantmentSuggestions);
            return;
        }

        Set<String> scoped = new TreeSet<>();
        for (PossibleTradeEntry entry : professionTrades) {
            if (!entry.getResultItemId().equals(typedItem)) continue;
            if (entry.getEnchantmentId() != null) {
                scoped.add(entry.getEnchantmentId().toString());
            }
            for (PossibleTradeEntry.RandomEnchantOption opt : entry.getPossibleRandomEnchants()) {
                scoped.add(opt.id().toString());
            }
        }
        enchantmentIdInput.setSuggestions(scoped.isEmpty() ? enchantmentSuggestions : List.copyOf(scoped));
    }

    private void updatePriceWarning() {
        statusText = Component.empty();
        if (professionTrades.isEmpty() || minecraft == null || minecraft.level == null
                || itemIdInput == null || paymentItemInput == null || maxPriceInput == null) {
            warningText = Component.empty();
            return;
        }

        ResourceLocation enchId = enchantmentIdInput != null ? parseEnchantmentSilent(enchantmentIdInput.getValue()) : null;
        ResourceLocation itemId = parseItemSilent(itemIdInput.getValue());
        if (enchId == null && itemId == null) {
            warningText = Component.empty();
            return;
        }

        ResourceLocation paymentId = parseItemSilent(paymentItemInput.getValue());
        int enchLevel = parseIntSilent(enchantmentLevelInput != null ? enchantmentLevelInput.getValue() : "1", 1);
        int enteredPrice = parseIntSilent(maxPriceInput.getValue(), 64);

        VillagerTradeAnalyzer.PriceCheckResult res = VillagerTradeAnalyzer.checkFilterPrice(
            professionTrades, itemId, enchId, enchLevel, paymentId, anyPayment);

        String profLabel = professionName != null && !professionName.isEmpty() ? professionName : "This villager";
        if (!res.tradeOffered()) {
            warningText = Component.translatable("gui.easyautocycler.filter.warn.not_offered", profLabel);
            warningColor = GuiTheme.WARNING;
        } else if (enchId != null && !res.enchantLevelAchievable()) {
            warningText = Component.translatable("gui.easyautocycler.filter.warn.level_unachievable",
                profLabel, res.maxAchievableEnchantLevel());
            warningColor = GuiTheme.WARNING;
        } else if (enteredPrice < res.minPossiblePrice()) {
            warningText = Component.translatable("gui.easyautocycler.filter.warn.below_min_price",
                enteredPrice, res.minPossiblePrice(), res.paymentUnit());
            warningColor = GuiTheme.WARNING;
        } else {
            String range = res.minPossiblePrice() < res.maxPossiblePrice()
                ? res.minPossiblePrice() + "-" + res.maxPossiblePrice()
                : String.valueOf(res.minPossiblePrice());
            warningText = Component.translatable("gui.easyautocycler.filter.info.base_price",
                range, res.paymentUnit());
            warningColor = GuiTheme.ACCENT;
        }
    }

    private void saveFilter() {
        if (minecraft == null || minecraft.level == null) return;
        statusText = Component.empty();

        ResourceLocation enchantmentId = enchantmentIdInput != null
            ? parseEnchantment(enchantmentIdInput.getValue())
            : null;
        if (!statusText.getString().isEmpty()) return;
        ResourceLocation itemId = parseItem(itemIdInput.getValue(), "gui.easyautocycler.filter.error.invalid_item_id");
        if (!statusText.getString().isEmpty()) return;
        ResourceLocation paymentId = parseItem(paymentItemInput.getValue(), "gui.easyautocycler.filter.error.invalid_payment_item");
        if (!statusText.getString().isEmpty()) return;

        Integer level = enchantmentLevelInput != null
            ? parseNumber(enchantmentLevelInput.getValue(), 1, Integer.MAX_VALUE, 1,
                "gui.easyautocycler.filter.error.invalid_level")
            : 1;
        if (level == null) return;
        Integer count = parseNumber(minCountInput.getValue(), 1, Integer.MAX_VALUE, 1,
            "gui.easyautocycler.filter.error.invalid_count");
        if (count == null) return;
        Integer price = parseNumber(maxPriceInput.getValue(), 1, 64, 64,
            "gui.easyautocycler.filter.error.invalid_price");
        if (price == null) return;

        filter.setEnchantmentId(enchantmentId);
        filter.setEnchantmentLevel(level);
        filter.setItemId(itemId);
        filter.setMinCount(count);
        filter.setPaymentItemId(paymentId);
        filter.setAnyPaymentItem(anyPayment);
        filter.setMaxPrice(price);

        if (!filter.isValid()) {
            setError(Component.translatable("gui.easyautocycler.filter.error.no_criteria"));
            return;
        }

        onSave.accept(0);
        onClose();
    }

    @Nullable
    private ResourceLocation parseEnchantmentSilent(String raw) {
        if (minecraft == null || minecraft.level == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;
        try {
            ResourceLocation id = ResourceLocation.parse(value);
            if (minecraft.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getOptional(id).isPresent()) {
                return id;
            }
        } catch (RuntimeException ignored) {}
        return null;
    }

    @Nullable
    private ResourceLocation parseItemSilent(String raw) {
        if (minecraft == null || minecraft.level == null) return null;
        String value = raw.trim();
        if (value.isEmpty()) return null;
        try {
            ResourceLocation id = ResourceLocation.parse(value);
            if (minecraft.level.registryAccess().registryOrThrow(Registries.ITEM).getOptional(id).isPresent()) {
                return id;
            }
        } catch (RuntimeException ignored) {}
        return null;
    }

    private static int parseIntSilent(String raw, int fallback) {
        String value = raw == null ? "" : raw.trim();
        if (value.isEmpty()) return fallback;
        try {
            return Integer.parseInt(value);
        } catch (NumberFormatException ignored) {
            return fallback;
        }
    }

    @Nullable
    private ResourceLocation parseEnchantment(String raw) {
        String value = raw.trim();
        if (value.isEmpty()) return null;
        try {
            ResourceLocation id = ResourceLocation.parse(value);
            Enchantment entry = minecraft.level.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getOptional(id).orElse(null);
            if (entry != null) return id;
        } catch (RuntimeException ignored) {}
        setError(Component.translatable("gui.easyautocycler.filter.error.invalid_enchantment_id", value));
        return null;
    }

    @Nullable
    private ResourceLocation parseItem(String raw, String errorKey) {
        String value = raw.trim();
        if (value.isEmpty()) return null;
        try {
            ResourceLocation id = ResourceLocation.parse(value);
            Item entry = minecraft.level.registryAccess().registryOrThrow(Registries.ITEM).getOptional(id).orElse(null);
            if (entry != null) return id;
        } catch (RuntimeException ignored) {}
        setError(Component.translatable(errorKey, value));
        return null;
    }

    @Nullable
    private Integer parseNumber(String raw, int minimum, int maximum, int fallback, String errorKey) {
        String value = raw.trim();
        if (value.isEmpty()) return fallback;
        try {
            int number = Integer.parseInt(value);
            if (number >= minimum && number <= maximum) return number;
        } catch (NumberFormatException ignored) {}
        setError(Component.translatable(errorKey, value));
        return null;
    }

    private void setError(Component message) {
        statusText = message.copy().withStyle(ChatFormatting.RED);
    }

    @Override
    public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.renderBackground(graphics, mouseX, mouseY, partialTick);
        if (panel != null) {
            GuiTheme.panel(graphics, panel.x(), panel.y(), panel.right(), panel.bottom());
        }
    }

    @Override
    public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
        super.render(graphics, mouseX, mouseY, partialTick);

        boolean dirty = hasUnsavedChanges();
        Component titleBase = professionName != null && !professionName.isEmpty()
            ? Component.translatable("gui.easyautocycler.filter.title_profession", professionName)
            : title;
        Component renderedTitle = dirty
            ? titleBase.copy().append(Component.literal(" *").withStyle(ChatFormatting.GOLD))
            : titleBase;
        graphics.drawString(font, renderedTitle, panel.innerLeft(), panel.y() + 9, GuiTheme.TEXT, false);

        Component subtitle = !statusText.getString().isEmpty()
            ? statusText
            : dirty ? Component.translatable("gui.easyautocycler.config.unsaved")
            : !professionTrades.isEmpty()
                ? Component.translatable("gui.easyautocycler.filter.subtitle_profession", professionName != null ? professionName : "Villager")
                : Component.translatable("gui.easyautocycler.filter.subtitle");
        FormattedCharSequence clippedSubtitle = Language.getInstance().getVisualOrder(
            font.substrByWidth(subtitle, panel.innerWidth()));
        graphics.drawString(font, clippedSubtitle, panel.innerLeft(), panel.y() + 22,
            !statusText.getString().isEmpty() ? GuiTheme.DANGER : dirty ? GuiTheme.WARNING : GuiTheme.MUTED, false);

        if (enchantmentIdInput != null && enchantmentLevelInput != null) {
            drawLabel(graphics, enchantmentIdInput, "gui.easyautocycler.filter.enchantment_id_short");
            drawLabel(graphics, enchantmentLevelInput, "gui.easyautocycler.filter.enchantment_level");
        }
        drawLabel(graphics, itemIdInput, "gui.easyautocycler.filter.item_id_short");
        drawLabel(graphics, minCountInput, "gui.easyautocycler.filter.min_count");
        drawLabel(graphics, paymentItemInput, "gui.easyautocycler.filter.payment_item_short");
        drawLabel(graphics, maxPriceInput, "gui.easyautocycler.filter.max_price");

        if (!warningText.getString().isEmpty()) {
            String clipped = font.plainSubstrByWidth(warningText.getString(), panel.innerWidth());
            graphics.drawString(font, clipped, panel.innerLeft(), warningY, warningColor, false);
        }

        if (enchantmentIdInput != null) {
            enchantmentIdInput.renderSuggestionList(graphics, mouseX, mouseY);
        }
        itemIdInput.renderSuggestionList(graphics, mouseX, mouseY);
        paymentItemInput.renderSuggestionList(graphics, mouseX, mouseY);

        graphics.flush();
    }

    private void drawLabel(GuiGraphics graphics, EditBox input, String key) {
        graphics.drawString(font, Component.translatable(key), input.getX(), input.getY() - 11, GuiTheme.MUTED, false);
    }

    private static String idString(@Nullable ResourceLocation id) {
        return id == null ? "" : id.toString();
    }

    private boolean hasUnsavedChanges() {
        boolean enchChanged = enchantmentIdInput != null && enchantmentLevelInput != null && (
            !initialEnchantmentId.equals(enchantmentIdInput.getValue())
                || !initialEnchantmentLevel.equals(enchantmentLevelInput.getValue()));
        return enchChanged
            || !initialItemId.equals(itemIdInput.getValue())
            || !initialMinCount.equals(minCountInput.getValue())
            || !initialPaymentItem.equals(paymentItemInput.getValue())
            || anyPayment != initialAnyPayment
            || !initialMaxPrice.equals(maxPriceInput.getValue());
    }

    @Nullable
    public GuiLayout.Bounds getPanelBounds() {
        return panel;
    }

    @Nullable
    public MerchantScreen getOriginMerchantScreen() {
        if (previousScreen instanceof ConfigScreen cs) return cs.getOriginMerchantScreen();
        return previousScreen instanceof MerchantScreen ms ? ms : null;
    }

    @Nullable
    public Rect2i getItemInputBounds() {
        return toRect(itemIdInput);
    }

    @Nullable
    public Rect2i getPaymentInputBounds() {
        return toRect(paymentItemInput);
    }

    @Nullable
    public Rect2i getEnchantmentInputBounds() {
        return toRect(enchantmentIdInput);
    }

    @Nullable
    private static Rect2i toRect(@Nullable EditBox box) {
        return box == null ? null : new Rect2i(box.getX(), box.getY(), box.getWidth(), box.getHeight());
    }

    public void applyJeiItemDrop(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || itemIdInput == null) return;
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        itemIdInput.setValue(itemId.toString());
        if (stack.is(Items.ENCHANTED_BOOK)) {
            applyFirstEnchantment(stack.get(DataComponents.STORED_ENCHANTMENTS));
        }
        refreshItemScopedEnchantments();
        updatePriceWarning();
    }

    public void applyJeiPaymentDrop(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || paymentItemInput == null) return;
        if (anyPayment) {
            anyPayment = false;
            if (anyPaymentButton != null) {
                anyPaymentButton.setValue(false);
            }
            paymentItemInput.setEditable(true);
            paymentItemInput.active = true;
        }
        ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
        paymentItemInput.setValue(itemId.toString());
        updatePriceWarning();
    }

    public void applyJeiEnchantmentDrop(@Nullable ItemStack stack) {
        if (stack == null || stack.isEmpty() || enchantmentIdInput == null) return;
        if (!applyFirstEnchantment(stack.get(DataComponents.STORED_ENCHANTMENTS))) {
            applyFirstEnchantment(stack.get(DataComponents.ENCHANTMENTS));
        }
        updatePriceWarning();
    }

    private boolean applyFirstEnchantment(@Nullable ItemEnchantments enchantments) {
        if (enchantments == null || enchantments.isEmpty() || enchantmentIdInput == null) return false;
        for (Holder<Enchantment> holder : enchantments.keySet()) {
            ResourceLocation id = holder.unwrapKey().map(ResourceKey::location).orElse(null);
            if (id != null) {
                enchantmentIdInput.setValue(id.toString());
                if (enchantmentLevelInput != null) {
                    enchantmentLevelInput.setValue(String.valueOf(enchantments.getLevel(holder)));
                }
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0) {
            if (enchantmentIdInput != null && enchantmentIdInput.isPointInDropdown(mouseX, mouseY)) {
                return enchantmentIdInput.mouseClicked(mouseX, mouseY, button);
            }
            if (itemIdInput != null && itemIdInput.isPointInDropdown(mouseX, mouseY)) {
                return itemIdInput.mouseClicked(mouseX, mouseY, button);
            }
            if (paymentItemInput != null && paymentItemInput.isPointInDropdown(mouseX, mouseY)) {
                return paymentItemInput.mouseClicked(mouseX, mouseY, button);
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public void onClose() {
        Minecraft.getInstance().setScreen(previousScreen);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }
}
