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
        shelf = state.getBlock() instanceof Furniture.Shelf;
        items = new SimpleContainer(shelf ? 6 : 27) {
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
                    if (shelf) { // everyone can see what stands on it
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
        }
        return tag;
    }

    @Override
    protected void readUpdate(CompoundTag tag) {
        super.readUpdate(tag);
        if (shelf) {
            readItems(tag);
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
