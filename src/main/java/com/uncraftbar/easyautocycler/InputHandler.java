package com.uncraftbar.easyautocycler;

import com.uncraftbar.easyautocycler.gui.ConfigScreen;
import com.uncraftbar.easyautocycler.gui.FilterEditorScreen;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MerchantScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;

public class InputHandler {

    @SubscribeEvent
    public void onKeyInput(InputEvent.Key event) {
        Minecraft mc = Minecraft.getInstance();
        Screen currentScreen = mc.screen;
        if (currentScreen != null) return;

        if (Keybindings.openTradesKey != null && Keybindings.openTradesKey.consumeClick()) {
            mc.setScreen(new ConfigScreen(null,
                    Component.translatable("gui.easyautocycler.config.title"),
                    ConfigScreen.Tab.POSSIBLE_TRADES));
            return;
        }

        if (Keybindings.openConfigKey != null && Keybindings.openConfigKey.consumeClick()) {
            EasyAutoCyclerMod.LOGGER.info("--- Open Config Key Pressed! ---");
            mc.setScreen(new ConfigScreen(null, Component.translatable("gui.easyautocycler.config.title")));
        }
    }

    @SubscribeEvent(priority = EventPriority.LOW)
    public void onScreenKeyPressed(ScreenEvent.KeyPressed.Pre event) {
        if (event.isCanceled()) return;
        Screen screen = event.getScreen();
        if (screen instanceof MerchantScreen merchantScreen) {
            Minecraft mc = Minecraft.getInstance();
            if (Keybindings.toggleAutoTradeKey != null
                    && Keybindings.toggleAutoTradeKey.matches(event.getKeyCode(), event.getScanCode())) {
                EasyAutoCyclerMod.LOGGER.info("--- Toggle Key Pressed (MerchantScreen)! ---");
                AutomationManager.INSTANCE.toggle();
                event.setCanceled(true);
                return;
            }
            if (Keybindings.openTradesKey != null
                    && Keybindings.openTradesKey.matches(event.getKeyCode(), event.getScanCode())) {
                mc.setScreen(new ConfigScreen(merchantScreen,
                        Component.translatable("gui.easyautocycler.config.title"),
                        ConfigScreen.Tab.POSSIBLE_TRADES));
                event.setCanceled(true);
            }
            return;
        }
        if (screen instanceof ConfigScreen || screen instanceof FilterEditorScreen) {
            if (!(screen.getFocused() instanceof EditBox)
                    && Keybindings.toggleAutoTradeKey != null
                    && Keybindings.toggleAutoTradeKey.matches(event.getKeyCode(), event.getScanCode())) {
                EasyAutoCyclerMod.LOGGER.info("--- Toggle Key Pressed ({})! ---", screen.getClass().getSimpleName());
                AutomationManager.INSTANCE.toggle();
                event.setCanceled(true);
            }
        }
    }
}
