package com.uncraftbar.easyautocycler;

import com.uncraftbar.easyautocycler.config.ClientConfig;
import com.uncraftbar.easyautocycler.gui.ConfigScreen;
import com.uncraftbar.easyautocycler.gui.CustomImageButton;
import com.uncraftbar.easyautocycler.gui.FilterEditorScreen;
import com.uncraftbar.easyautocycler.gui.GuiLayout;
import com.uncraftbar.easyautocycler.gui.GuiTheme;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

public class ClientEventHandler {

    private static final ResourceLocation CONFIG_BUTTON_NORMAL_RL = ResourceLocation.fromNamespaceAndPath(EasyAutoCyclerMod.MODID, "gui/config_button.png");
    private static final ResourceLocation CONFIG_BUTTON_HOVER_RL = ResourceLocation.fromNamespaceAndPath(EasyAutoCyclerMod.MODID, "gui/config_button_highlighted.png"); // Use NORMAL if no hover

    private static final ResourceLocation PLAY_BUTTON_NORMAL_RL = ResourceLocation.fromNamespaceAndPath(EasyAutoCyclerMod.MODID, "gui/play_button.png");
    private static final ResourceLocation PLAY_BUTTON_HOVER_RL = ResourceLocation.fromNamespaceAndPath(EasyAutoCyclerMod.MODID, "gui/play_button_highlighted.png"); // Use NORMAL if no hover

    private int lastCycles = -1;
    private int lastMaxCycles = -1;
    private int lastQuitSec = -1;
    private int lastDisplayedSec = -1;
    private int lastDelayTicks = -1;
    private String cachedHudText = "";
    private int cachedHudWidth = 0;


    @SubscribeEvent
    public void onScreenInitPost(ScreenEvent.Init.Post event) {
        Screen screen = event.getScreen();

        if (screen instanceof MerchantScreen merchantScreen) {
            EasyAutoCyclerMod.LOGGER.debug("MerchantScreen opened. Adding custom image buttons (Static Toggle Icon)...");

            ClientConfig.Config clientConfig = ClientConfig.load();
            ClientConfig.ButtonLocation buttonLocation = clientConfig.parsedButtonLocation();
            if (buttonLocation == ClientConfig.ButtonLocation.NONE) {
                return;
            }

            int leftPos = (merchantScreen.width - 276) / 2;
            int topPos = (merchantScreen.height - 166) / 2;
            int buttonWidth = 18; int buttonHeight = 18; int buttonPadding = 2;
            int anchorX = buttonLocation == ClientConfig.ButtonLocation.TOP_RIGHT ? 250 : 107;
            int cycleButtonPosX = leftPos + anchorX + clientConfig.buttonOffsetX;
            int cycleButtonPosY = topPos + 8 + clientConfig.buttonOffsetY;
            int cycleButtonHeight = 14;
            int configButtonX = cycleButtonPosX; int configButtonY = cycleButtonPosY + cycleButtonHeight + buttonPadding;
            int toggleButtonX = cycleButtonPosX; int toggleButtonY = configButtonY + buttonHeight + buttonPadding;

            Minecraft mc = Minecraft.getInstance();

            CustomImageButton configButton = new CustomImageButton(
                    configButtonX, configButtonY, buttonWidth, buttonHeight,
                    CONFIG_BUTTON_NORMAL_RL,
                    CONFIG_BUTTON_HOVER_RL,
                    Component.translatable("gui.easyautocycler.button.config.tooltip"),
                    (button) -> {
                        if (mc != null) {
                            EasyAutoCyclerMod.LOGGER.debug("Opening ConfigScreen via setScreen.");
                            mc.setScreen(new ConfigScreen(merchantScreen, Component.translatable("gui.easyautocycler.config.title")));
                        }
                    }
            );

            CustomImageButton toggleButton = new CycleAwareImageButton(
                    merchantScreen,
                    toggleButtonX, toggleButtonY, buttonWidth, buttonHeight,
                    PLAY_BUTTON_NORMAL_RL,
                    PLAY_BUTTON_HOVER_RL,
                    Component.translatable("gui.easyautocycler.button.toggle.tooltip"),
                    (button) -> {
                        AutomationManager.INSTANCE.toggle();
                    }
            );

            event.addListener(configButton);
            event.addListener(toggleButton);

            EasyAutoCyclerMod.LOGGER.trace("Added Config and Toggle custom image buttons to MerchantScreen.");
        }
    }

    @SubscribeEvent public void onScreenClose(ScreenEvent.Closing event) {
        if (event.getScreen() instanceof MerchantScreen) {
            EasyAutoCyclerMod.LOGGER.debug("MerchantScreen closing."); } }
    @SubscribeEvent public void onClientTickPost(ClientTickEvent.Post event) {
        if (AutomationManager.INSTANCE.isRunning()) {AutomationManager.INSTANCE.clientTick(); } }

    @SubscribeEvent
    public void onScreenRenderPost(ScreenEvent.Render.Post event) {
        Screen screen = event.getScreen();
        if (!AutomationManager.INSTANCE.isRunning()) return;

        boolean isMerchant = screen instanceof MerchantScreen;
        boolean isConfig = screen instanceof ConfigScreen;
        boolean isEditor = screen instanceof FilterEditorScreen;
        if (!isMerchant && !isConfig && !isEditor) return;

        Minecraft mc = Minecraft.getInstance();

        AutomationManager mgr = AutomationManager.INSTANCE;
        int cycles = mgr.getCurrentCycles();
        int maxCycles = mgr.getMaxCycles();
        int quitSec = mgr.getQuitAfterSeconds();
        int displayedSec = quitSec > 0 ? mgr.getRemainingSeconds() : mgr.getElapsedSeconds();
        int delayTicks = mgr.getCycleDelayTicks();

        if (cycles != lastCycles || maxCycles != lastMaxCycles || quitSec != lastQuitSec
                || displayedSec != lastDisplayedSec || delayTicks != lastDelayTicks) {
            lastCycles = cycles;
            lastMaxCycles = maxCycles;
            lastQuitSec = quitSec;
            lastDisplayedSec = displayedSec;
            lastDelayTicks = delayTicks;

            StringBuilder sb = new StringBuilder("Cycling: ");
            sb.append(cycles);
            if (maxCycles > 0) {
                sb.append('/').append(maxCycles);
            }
            sb.append("  |  ");
            if (quitSec > 0) {
                sb.append("Quit in ").append(displayedSec).append("s");
            } else {
                sb.append(displayedSec).append("s");
            }
            sb.append("  |  ");
            sb.append(delayTicks <= 0 ? "Max speed" : delayTicks + "t delay");

            cachedHudText = sb.toString();
            cachedHudWidth = mc.font.width(cachedHudText);
        }

        String text = cachedHudText;
        int textWidth = cachedHudWidth;
        int boxW;
        int boxX;
        int boxY;

        if (isMerchant) {
            int leftPos = (screen.width - 276) / 2;
            int topPos = (screen.height - 166) / 2;
            boxW = textWidth + 12;
            boxX = leftPos + (276 - boxW) / 2;
            boxY = Math.max(4, topPos - 18);
        } else {
            GuiLayout.Bounds panel = isConfig
                ? ((ConfigScreen) screen).getPanelBounds()
                : ((FilterEditorScreen) screen).getPanelBounds();
            if (panel == null) return;
            boxW = textWidth + 12;
            if (boxW > panel.innerWidth() - 185) {
                text = "Cycling: " + cycles;
                textWidth = mc.font.width(text);
                boxW = textWidth + 12;
            }
            boxX = Math.max(panel.innerLeft(), panel.innerRight() - boxW);
            boxY = panel.y() + 5;
        }

        GuiGraphics graphics = event.getGuiGraphics();
        graphics.fill(boxX, boxY, boxX + boxW, boxY + 14, GuiTheme.PANEL);
        GuiTheme.outline(graphics, boxX, boxY, boxX + boxW, boxY + 14, GuiTheme.ACCENT);
        graphics.drawString(mc.font, text, boxX + 6, boxY + 3, GuiTheme.TEXT, false);
    }
    private static class CycleAwareImageButton extends CustomImageButton {
        private final MerchantScreen merchantScreen;
        private boolean cycleAvailable;
        private long lastRefreshMs = 0L;

        CycleAwareImageButton(MerchantScreen merchantScreen, int x, int y, int width, int height,
                              ResourceLocation textureNormal, ResourceLocation textureHover,
                              Component tooltip, OnPress onPress) {
            super(x, y, width, height, textureNormal, textureHover, tooltip, onPress);
            this.merchantScreen = merchantScreen;
            refreshCycleAvailability();
        }

        private void refreshCycleAvailability() {
            // Keep visible=true: Minecraft stops invoking the inner render hook for invisible widgets,
            // which would permanently prevent a temporarily unavailable button from recovering.
            this.cycleAvailable = AutomationManager.INSTANCE.canCycle(this.merchantScreen.getMenu());
            this.active = this.cycleAvailable;
            this.lastRefreshMs = System.currentTimeMillis();
        }

        @Override
        public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTicks) {
            if (System.currentTimeMillis() - this.lastRefreshMs >= 100L) {
                refreshCycleAvailability();
            }
            if (this.cycleAvailable) {
                super.renderWidget(guiGraphics, mouseX, mouseY, partialTicks);
            }
        }

        @Override
        public void onPress() {
            refreshCycleAvailability();
            if (this.cycleAvailable) {
                super.onPress();
            }
        }
    }

}
