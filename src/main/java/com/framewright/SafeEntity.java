package com.framewright;

import java.util.UUID;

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
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.common.capabilities.Capability;
import net.minecraftforge.common.capabilities.ForgeCapabilities;
import net.minecraftforge.common.util.LazyOptional;
import net.minecraftforge.items.IItemHandler;
import net.minecraftforge.items.wrapper.InvWrapper;

/** Contents, owner and lock of a safe. Pipes only get in as far as the owner allows. */
public class SafeEntity extends CoverEntity implements MenuProvider {
    private static final int SIZE = 54;
    private final SimpleContainer items = new SimpleContainer(SIZE) {
        @Override
        public void setChanged() {
            super.setChanged();
            if (level != null) {
                SafeEntity.this.setChanged();
                level.updateNeighbourForOutputSignal(worldPosition, getBlockState().getBlock());
            }
        }

        @Override
        public boolean stillValid(Player player) {
            return Container.stillValidBlockEntity(SafeEntity.this, player) && allows(player);
        }
    };
    private UUID owner;
    private boolean locked = true;
    /** 0 none, 1 in and out, 2 in only, 3 out only. */
    private int automation;
    private LazyOptional<IItemHandler> handler = LazyOptional.of(Gate::new);

    private class Gate extends InvWrapper {
        Gate() {
            super(items);
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return automation == 1 || automation == 2 ? super.insertItem(slot, stack, simulate) : stack;
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return automation == 1 || automation == 3 ? super.extractItem(slot, amount, simulate) : ItemStack.EMPTY;
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            if (automation == 1) {
                super.setStackInSlot(slot, stack);
            }
        }
    }

    public SafeEntity(BlockPos pos, BlockState state) {
        super(Framewright.SAFE_ENTITY.get(), pos, state);
    }

    public SimpleContainer items() {
        return items;
    }

    public void setOwner(Player player) {
        owner = player.getUUID();
        setChanged();
    }

    public boolean owns(Player player) {
        return owner == null || owner.equals(player.getUUID());
    }

    public boolean allows(Player player) {
        return !locked || owns(player) || player.getAbilities().instabuild && player.hasPermissions(2);
    }

    public boolean toggleLock() {
        locked = !locked;
        changed();
        return locked;
    }

    public int nextAutomation() {
        automation = (automation + 1) % 4;
        setChanged();
        return automation;
    }

    @Override
    public Component getDisplayName() {
        return Component.translatable("block.framewright.safe");
    }

    @Override
    public AbstractContainerMenu createMenu(int id, Inventory inventory, Player player) {
        return ChestMenu.sixRows(id, inventory, items);
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        for (int i = 0; i < SIZE; i++) {
            list.set(i, items.getItem(i));
        }
        ContainerHelper.saveAllItems(tag, list);
        tag.putInt("automation", automation);
        writeLock(tag);
    }

    private void writeLock(CompoundTag tag) {
        tag.putBoolean("locked", locked);
        if (owner != null) {
            tag.putUUID("owner", owner);
        }
    }

    private void readLock(CompoundTag tag) {
        locked = !tag.contains("locked") || tag.getBoolean("locked");
        owner = tag.hasUUID("owner") ? tag.getUUID("owner") : null;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        NonNullList<ItemStack> list = NonNullList.withSize(SIZE, ItemStack.EMPTY);
        ContainerHelper.loadAllItems(tag, list);
        for (int i = 0; i < SIZE; i++) {
            items.setItem(i, list.get(i));
        }
        automation = Math.floorMod(tag.getInt("automation"), 4);
        readLock(tag);
    }

    /** The client needs the lock too, or it would show cracks on a safe that will not break. */
    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        writeLock(tag);
        return tag;
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        readLock(tag);
        super.handleUpdateTag(tag);
    }

    @Override
    public void onDataPacket(net.minecraft.network.Connection connection, net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket packet) {
        if (packet.getTag() != null) {
            readLock(packet.getTag());
        }
        super.onDataPacket(connection, packet);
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
        handler = LazyOptional.of(Gate::new);
    }
}
