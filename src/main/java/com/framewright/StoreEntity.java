package com.framewright;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.NonNullList;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.Container;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.MenuProvider;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;

/** What lies in a cabinet or on a shelf. */
public class StoreEntity extends CoverEntity implements MenuProvider {
    private final boolean shelf;
    private boolean loading;
    private final SimpleContainer items;
    private LazyOptional<IItemHandler> handler;

    public StoreEntity(BlockPos pos, BlockState state) {
        super(Framewright.STORE_ENTITY.get(), pos, state);
        shelf = state.getBlock() instanceof Furniture.Store store && store.shows();
        items = new SimpleContainer(state.getBlock() instanceof Furniture.Store store ? store.size() : 27) {
            @Override
            public int getMaxStackSize() {
                return shelf ? 1 : super.getMaxStackSize();
            }

            @Override
            public void setChanged() {
                super.setChanged();
                if (level != null && !loading) {
                    StoreEntity.this.setChanged();
                    level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
                    if (shelf || changedOnTop()) { // everyone can see what stands on it
                        level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
                    }
                }
            }

            @Override
            public boolean stillValid(Player player) {
                return Container.stillValidBlockEntity(StoreEntity.this, player);
            }
        };
        handler = LazyOptional.of(() -> new InvWrapper(items));
    }

    /** What a barrel has most of, or nothing, and how full it is, from 0 to 8. */
    private ItemStack top = ItemStack.EMPTY;
    private int full;

    public ItemStack top() {
        return top;
    }

    public int full() {
        return full;
    }

    /** Looks what lies on top now. True if that is something else than before, so that hoppers do not send news all the time. */
    private boolean changedOnTop() {
        if (!(getBlockState().getBlock() instanceof Market.Barrel)) {
            return false;
        }
        java.util.Map<net.minecraft.world.item.Item, Integer> sum = new java.util.LinkedHashMap<>();
        double used = 0;
        for (int i = 0; i < items.getContainerSize(); i++) {
            ItemStack one = items.getItem(i);
            if (!one.isEmpty()) {
                sum.merge(one.getItem(), one.getCount(), Integer::sum);
                used += (double) one.getCount() / one.getMaxStackSize();
            }
        }
        net.minecraft.world.item.Item most = sum.entrySet().stream().max(java.util.Map.Entry.comparingByValue()).map(java.util.Map.Entry::getKey).orElse(null);
        int level = used == 0 ? 0 : Math.max(1, (int) Math.round(used * 8 / items.getContainerSize()));
        if (most == (top.isEmpty() ? null : top.getItem()) && level == full) {
            return false;
        }
        top = ItemStack.EMPTY;
        for (int i = 0; i < items.getContainerSize() && top.isEmpty(); i++) {
            if (most != null && items.getItem(i).is(most)) {
                top = items.getItem(i).copyWithCount(1);
            }
        }
        full = level;
        return true;
    }

    public SimpleContainer items() {
        return items;
    }

    @Override
    public Component getDisplayName() {
        return getBlockState().getBlock().getName();
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return shelf ? null : ChestMenu.threeRows(id, inventory, items);
    }

    private void writeItems(CompoundTag tag) {
        NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
        for (int i = 0; i < list.size(); i++) {
            list.set(i, items.getItem(i));
        }
        ContainerHelper.saveAllItems(tag, list);
    }

    private void readItems(CompoundTag tag) {
        NonNullList<ItemStack> list = NonNullList.withSize(items.getContainerSize(), ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, list);
        loading = true;
        for (int i = 0; i < list.size(); i++) {
            items.setItem(i, list.get(i));
        }
        loading = false;
        changedOnTop();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeItems(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        readItems(tag);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        if (shelf) {
            writeItems(tag);
        } else if (getBlockState().getBlock() instanceof Market.Barrel) { // only what one sees, not all that is in it
            tag.put("top", top.save(new CompoundTag()));
            tag.putInt("full", full);
        }
        return tag;
    }

    @Override
    protected void readUpdate(CompoundTag tag) {
        super.readUpdate(tag);
        if (shelf) {
            readItems(tag);
        } else {
            top = ItemStack.of(tag.getCompound("top"));
            full = tag.getInt("full");
        }
    }

    @Override
    public <T> LazyOptional<T> getCapability(Capability<T> capability, Direction side) {
        return capability == ForgeCapabilities.ITEM_HANDLER && !remove ? handler.cast() : super.getCapability(capability, side);
    }

    @Override
    public void invalidateCaps() {
        super.invalidateCaps();
        handler.invalidate();
    }

    @Override
    public void reviveCaps() {
        super.reviveCaps();
        handler = LazyOptional.of(() -> new InvWrapper(items));
    }
}
