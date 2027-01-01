package com.framewright;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import net.minecraft.core.NonNullList;
import net.minecraft.core.RegistryAccess;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.Container;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.level.Level;

/** Something the bench makes: what it costs, and the tab it is on. */
public record BenchRecipe(ResourceLocation id, String group, int order, List<Cost> costs, ItemStack result) implements Recipe<Container> {
    public record Cost(Ingredient what, int count) {
        public int have(Inventory from) {
            int out = 0;
            for (ItemStack stack : from.items) {
                out += what.test(stack) ? stack.getCount() : 0;
            }
            return out;
        }
    }

    /** All of them, in the same order on server and client. */
    public static List<BenchRecipe> all(Level level) {
        List<BenchRecipe> out = new ArrayList<>(level.getRecipeManager().getAllRecipesFor(Framewright.BENCH_RECIPES.get()));
        out.sort(Comparator.comparingInt(BenchRecipe::order).thenComparing(BenchRecipe::id));
        return out;
    }

    /** How many times this can be made with what somebody carries. */
    public int times(Inventory from) {
        int out = Integer.MAX_VALUE;
        for (Cost cost : costs) {
            out = Math.min(out, cost.have(from) / cost.count);
        }
        return costs.isEmpty() ? 0 : out;
    }

    /** How many times it takes for a stack. */
    public int stack() {
        return Math.max(1, result.getMaxStackSize() / result.getCount());
    }

    /** Takes the costs; only to be called when {@link #times} says there is enough. */
    public void pay(Inventory from, int times) {
        for (Cost cost : costs) {
            int left = cost.count * times;
            for (ItemStack stack : from.items) {
                if (left > 0 && cost.what.test(stack)) {
                    int take = Math.min(left, stack.getCount());
                    stack.shrink(take);
                    left -= take;
                }
            }
        }
        from.setChanged();
    }

    @Override
    public boolean matches(Container container, Level level) {
        return false; // the bench takes things from the player, not from slots
    }

    @Override
    public ItemStack assemble(Container container, RegistryAccess access) {
        return result.copy();
    }

    @Override
    public boolean canCraftInDimensions(int width, int height) {
        return true;
    }

    @Override
    public ItemStack getResultItem(RegistryAccess access) {
        return result;
    }

    @Override
    public NonNullList<Ingredient> getIngredients() {
        NonNullList<Ingredient> out = NonNullList.create();
        costs.forEach(c -> out.add(c.what));
        return out;
    }

    /** Keeps it out of the recipe book, which has no page for it. */
    @Override
    public boolean isSpecial() {
        return true;
    }

    @Override
    public ItemStack getToastSymbol() {
        return new ItemStack(Framewright.BENCH_ITEM.get());
    }

    @Override
    public ResourceLocation getId() {
        return id;
    }

    @Override
    public RecipeSerializer<?> getSerializer() {
        return Framewright.BENCH_SERIALIZER.get();
    }

    @Override
    public RecipeType<?> getType() {
        return Framewright.BENCH_RECIPES.get();
    }

    public static class Serializer implements RecipeSerializer<BenchRecipe> {
        @Override
        public BenchRecipe fromJson(ResourceLocation id, JsonObject json) {
            List<Cost> costs = new ArrayList<>();
            for (JsonElement one : GsonHelper.getAsJsonArray(json, "costs")) {
                JsonObject cost = one.getAsJsonObject();
                costs.add(new Cost(Ingredient.fromJson(cost.get("ingredient")), Math.max(1, GsonHelper.getAsInt(cost, "count", 1))));
            }
            return new BenchRecipe(id, GsonHelper.getAsString(json, "group", "other"), GsonHelper.getAsInt(json, "order", 1000), List.copyOf(costs),
                ShapedRecipe.itemStackFromJson(GsonHelper.getAsJsonObject(json, "result")));
        }

        @Override
        public BenchRecipe fromNetwork(ResourceLocation id, FriendlyByteBuf buf) {
            String group = buf.readUtf();
            int order = buf.readVarInt();
            List<Cost> costs = buf.readList(b -> new Cost(Ingredient.fromNetwork(b), b.readVarInt()));
            return new BenchRecipe(id, group, order, List.copyOf(costs), buf.readItem());
        }

        @Override
        public void toNetwork(FriendlyByteBuf buf, BenchRecipe recipe) {
            buf.writeUtf(recipe.group);
            buf.writeVarInt(recipe.order);
            buf.writeCollection(recipe.costs, (b, c) -> {
                c.what.toNetwork(b);
                b.writeVarInt(c.count);
            });
            buf.writeItem(recipe.result);
        }
    }
}
