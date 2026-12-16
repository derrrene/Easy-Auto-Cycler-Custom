package com.uncraftbar.easyautocycler.compat.jei;

import com.uncraftbar.easyautocycler.EasyAutoCyclerMod;
import com.uncraftbar.easyautocycler.gui.ConfigScreen;
import com.uncraftbar.easyautocycler.gui.FilterEditorScreen;
import com.uncraftbar.easyautocycler.gui.GuiLayout;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.handlers.IGhostIngredientHandler;
import mezz.jei.api.gui.handlers.IGuiProperties;
import mezz.jei.api.ingredients.ITypedIngredient;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Optional JEI integration so JEI renders beside ConfigScreen and FilterEditorScreen
 * and supports dragging items/enchanted books directly into filter inputs.
 */
@JeiPlugin
public class EasyAutoCyclerJeiPlugin implements IModPlugin {
    private static final ResourceLocation UID =
        ResourceLocation.fromNamespaceAndPath(EasyAutoCyclerMod.MODID, "jei_plugin");

    @Override
    public ResourceLocation getPluginUid() {
        return UID;
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        registration.addGuiScreenHandler(ConfigScreen.class,
            screen -> toGuiProperties(ConfigScreen.class, screen, screen.getPanelBounds()));
        registration.addGuiScreenHandler(FilterEditorScreen.class,
            screen -> toGuiProperties(FilterEditorScreen.class, screen, screen.getPanelBounds()));
        registration.addGhostIngredientHandler(FilterEditorScreen.class, new FilterGhostIngredientHandler());
    }

    @Nullable
    private static IGuiProperties toGuiProperties(
        Class<? extends Screen> screenClass,
        Screen screen,
        @Nullable GuiLayout.Bounds bounds
    ) {
        if (bounds == null) return null;
        return new IGuiProperties() {
            @Override
            public Class<? extends Screen> screenClass() {
                return screenClass;
            }

            @Override
            public int guiLeft() {
                return bounds.x();
            }

            @Override
            public int guiTop() {
                return bounds.y();
            }

            @Override
            public int guiXSize() {
                return bounds.width();
            }

            @Override
            public int guiYSize() {
                return bounds.height();
            }

            @Override
            public int screenWidth() {
                return screen.width;
            }

            @Override
            public int screenHeight() {
                return screen.height;
            }
        };
    }

    private static final class FilterGhostIngredientHandler implements IGhostIngredientHandler<FilterEditorScreen> {
        @Override
        public <I> List<Target<I>> getTargetsTyped(
            FilterEditorScreen gui,
            ITypedIngredient<I> ingredient,
            boolean doStart
        ) {
            if (ingredient.getType() != VanillaTypes.ITEM_STACK) {
                return List.of();
            }
            ItemStack stack = ingredient.getCastIngredient(VanillaTypes.ITEM_STACK);
            if (stack == null || stack.isEmpty()) {
                return List.of();
            }

            List<Target<I>> targets = new ArrayList<>();
            addItemTarget(targets, gui.getItemInputBounds(), s -> gui.applyJeiItemDrop(s));
            addItemTarget(targets, gui.getPaymentInputBounds(), s -> gui.applyJeiPaymentDrop(s));
            addItemTarget(targets, gui.getEnchantmentInputBounds(), s -> gui.applyJeiEnchantmentDrop(s));
            return targets;
        }

        @SuppressWarnings("unchecked")
        private static <I> void addItemTarget(
            List<Target<I>> targets,
            @Nullable Rect2i area,
            Consumer<ItemStack> handler
        ) {
            if (area == null) return;
            targets.add(new Target<>() {
                @Override
                public Rect2i getArea() {
                    return area;
                }

                @Override
                public void accept(I ingredient) {
                    if (ingredient instanceof ItemStack stack) {
                        handler.accept(stack);
                    }
                }
            });
        }

        @Override
        public void onComplete() {}
    }
}
