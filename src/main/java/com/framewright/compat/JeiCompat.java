package com.framewright.compat;

import com.framewright.BenchRecipe;
import com.framewright.Framewright;

import java.util.Arrays;

import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IRecipeCatalystRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Shows in JEI what the bench makes. */
@JeiPlugin
public class JeiCompat implements IModPlugin {
    private static final RecipeType<BenchRecipe> TYPE = RecipeType.create(Framewright.ID, "bench", BenchRecipe.class);

    @Override
    public ResourceLocation getPluginUid() {
        return new ResourceLocation(Framewright.ID, "jei");
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        registration.addRecipeCategories(new Category(registration.getJeiHelpers().getGuiHelper()));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        registration.addRecipes(TYPE, BenchRecipe.all(Minecraft.getInstance().level));
    }

    @Override
    public void registerRecipeCatalysts(IRecipeCatalystRegistration registration) {
        registration.addRecipeCatalyst(new ItemStack(Framewright.BENCH_ITEM.get()), TYPE);
    }

    private static final class Category implements IRecipeCategory<BenchRecipe> {
        private final IGuiHelper help;
        private final IDrawable icon;
        private final IDrawable arrow;

        Category(IGuiHelper help) {
            this.help = help;
            icon = help.createDrawableItemStack(new ItemStack(Framewright.BENCH_ITEM.get()));
            arrow = help.getRecipeArrow();
        }

        @Override
        public RecipeType<BenchRecipe> getRecipeType() {
            return TYPE;
        }

        @Override
        public Component getTitle() {
            return Framewright.BENCH.get().getName();
        }

        @Override
        public int getWidth() {
            return 140;
        }

        @Override
        public int getHeight() {
            return 32;
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public ResourceLocation getRegistryName(BenchRecipe recipe) {
            return recipe.id();
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, BenchRecipe recipe, IFocusGroup focuses) {
            for (int i = 0; i < recipe.costs().size(); i++) {
                BenchRecipe.Cost cost = recipe.costs().get(i);
                builder.addSlot(RecipeIngredientRole.INPUT, 1 + i * 20, 14).setBackground(help.getSlotDrawable(), -1, -1)
                    .addItemStacks(Arrays.stream(cost.what().getItems()).map(s -> s.copyWithCount(cost.count())).toList());
            }
            builder.addSlot(RecipeIngredientRole.OUTPUT, 118, 14).setBackground(help.getSlotDrawable(), -1, -1).addItemStack(recipe.result());
        }

        @Override
        public void draw(BenchRecipe recipe, IRecipeSlotsView slots, GuiGraphics g, double mouseX, double mouseY) {
            arrow.draw(g, 88, 14);
            g.drawString(Minecraft.getInstance().font, Component.translatable("gui.framewright.tab." + recipe.group()), 0, 1, 0xFF303030, false);
        }
    }
}
