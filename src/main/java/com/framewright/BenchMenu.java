package com.framewright;

import java.util.List;

import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

/** Works straight from what the player carries, so nothing has to be put in slots, and nothing is left behind in them. */
public class BenchMenu extends AbstractContainerMenu {
    public static final int LEFT = 44;
    public static final int TOP = 140;
    private final ContainerLevelAccess access;
    /** The place of each in this list is what the client sends. */
    public final List<BenchRecipe> recipes;

    public BenchMenu(int id, Inventory inventory) {
        this(id, inventory, ContainerLevelAccess.NULL);
    }

    public BenchMenu(int id, Inventory inventory, ContainerLevelAccess access) {
        super(Framewright.BENCH_MENU.get(), id);
        this.access = access;
        recipes = BenchRecipe.all(inventory.player.level());
        for (int row = 0; row < 3; row++) {
            for (int x = 0; x < 9; x++) {
                addSlot(new Slot(inventory, 9 + row * 9 + x, LEFT + x * 18, TOP + row * 18));
            }
        }
        for (int x = 0; x < 9; x++) {
            addSlot(new Slot(inventory, x, LEFT + x * 18, TOP + 58));
        }
    }

    /** One byte is sent: the place in the list to make it once, or below zero to make a whole stack. */
    public static int button(int index, boolean stack) {
        return stack ? -1 - index : index;
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        int index = id < 0 ? -1 - id : id;
        if (index >= recipes.size()) {
            return false;
        }
        BenchRecipe recipe = recipes.get(index);
        int times = Math.min(recipe.times(player.getInventory()), id < 0 ? recipe.stack() : 1);
        if (times <= 0) {
            return false;
        }
        recipe.pay(player.getInventory(), times);
        for (int left = recipe.result().getCount() * times; left > 0;) {
            ItemStack made = recipe.result().copyWithCount(Math.min(left, recipe.result().getMaxStackSize()));
            left -= made.getCount();
            made.onCraftedBy(player.level(), player, made.getCount());
            if (!player.getInventory().add(made) || !made.isEmpty()) {
                player.drop(made, false);
            }
        }
        access.execute((level, pos) -> level.playSound(null, pos, SoundEvents.UI_STONECUTTER_TAKE_RESULT, SoundSource.BLOCKS, 0.8F, 1.0F));
        return true;
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack before = stack.copy();
        if (!(index < 27 ? moveItemStackTo(stack, 27, 36, false) : moveItemStackTo(stack, 0, 27, false))) {
            return ItemStack.EMPTY;
        }
        if (stack.isEmpty()) {
            slot.set(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return before;
    }

    @Override
    public boolean stillValid(Player player) {
        return stillValid(access, player, Framewright.BENCH.get());
    }
}
