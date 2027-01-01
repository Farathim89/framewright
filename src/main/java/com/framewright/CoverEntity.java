package com.framewright;

import java.util.Arrays;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.Packet;
import net.minecraft.network.protocol.game.ClientGamePacketListener;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraftforge.client.model.data.ModelData;
import net.minecraftforge.client.model.data.ModelProperty;

/** Remembers what a framewright block looks like. */
public class CoverEntity extends BlockEntity {
    public static final ModelProperty<Look> LOOK = new ModelProperty<>();

    /** Everything that changes how the block is drawn. Used as a cache key, so it never changes once made. */
    public record Look(BlockState cover, int dye, int design, int overlay, BlockState insert, int corners, int place, List<Side> sides, int picture, int ink) {
        public static final Look NONE = new Look(null, -1, 0, 0, null, 0xFFFF);

        public Look(BlockState cover, int dye, int design, int overlay, BlockState insert, int corners) {
            this(cover, dye, design, overlay, insert, corners, 0, List.of(), 0, 15);
        }

        public Look at(int newPlace) {
            return new Look(cover, dye, design, overlay, insert, corners, newPlace, sides, picture, ink);
        }

        public Side side(Direction way) {
            return sides.isEmpty() || way == null ? Side.NONE : sides.get(way.ordinal());
        }

        public BlockState coverOn(Direction way) {
            BlockState own = side(way).cover();
            return own == null ? cover : own;
        }

        public int dyeOn(Direction way) {
            int own = side(way).dye();
            return own < 0 ? dye : own;
        }
    }

    /** What one side wears instead of the rest. */
    public record Side(BlockState cover, int dye) {
        public static final Side NONE = new Side(null, -1);
    }

    private BlockState cover;
    private ItemStack coverItem = ItemStack.EMPTY;
    private int dye = -1;
    private int design;
    private int overlay;
    /** A plant in a pot, or glass in a window. */
    private BlockState insert;
    private ItemStack insertItem = ItemStack.EMPTY;
    /** Heights of the adjustable block's corners minus one, 4 bits each: NW, NE, SW, SE. */
    private int corners = 0xFFFF;
    /** Where this piece sits in a big door, see {@link Shaped#place}. */
    private int place;
    private final Side[] sides = {Side.NONE, Side.NONE, Side.NONE, Side.NONE, Side.NONE, Side.NONE};
    private final ItemStack[] sideItems = {ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY};
    /** On flags and banners: which picture, or 0, and its dye. */
    private int picture;
    private int ink = 15;
    private Look look = Look.NONE;

    public CoverEntity(BlockPos pos, BlockState state) {
        this(Framewright.COVER_ENTITY.get(), pos, state);
    }

    protected CoverEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    public Look look() {
        return look;
    }

    public BlockState cover() {
        return cover;
    }

    public ItemStack coverItem() {
        return coverItem;
    }

    public ItemStack insertItem() {
        return insertItem;
    }

    public void setCover(BlockState state, ItemStack item) {
        cover = state;
        coverItem = item.copyWithCount(item.isEmpty() ? 0 : 1);
        changed();
    }

    public void setDye(int id) {
        dye = id;
        changed();
    }

    public void setDesign(int id) {
        design = id;
        changed();
    }

    public void setPicture(int id, int colour) {
        picture = id;
        ink = colour;
        changed();
    }

    public void setOverlay(int id) {
        overlay = id;
        changed();
    }

    public void setInsert(BlockState state, ItemStack item) {
        insert = state;
        insertItem = item.copyWithCount(item.isEmpty() ? 0 : 1);
        changed();
    }

    public ItemStack sideItem(Direction way) {
        return sideItems[way.ordinal()];
    }

    public void setSide(Direction way, BlockState state, ItemStack item) {
        sides[way.ordinal()] = new Side(state, sides[way.ordinal()].dye);
        sideItems[way.ordinal()] = item.copyWithCount(item.isEmpty() ? 0 : 1);
        changed();
    }

    public void setSideDye(Direction way, int id) {
        sides[way.ordinal()] = new Side(sides[way.ordinal()].cover, id);
        changed();
    }

    void clearCovers() {
        cover = null;
        coverItem = ItemStack.EMPTY;
        overlay = 0;
        Arrays.fill(sides, Side.NONE);
        Arrays.fill(sideItems, ItemStack.EMPTY);
        look = make();
    }

    public void setPlace(int value) {
        if (place != value) {
            place = value;
            changed();
        }
    }

    boolean sameLook(CoverEntity other) {
        return cover == other.cover && dye == other.dye && design == other.design && overlay == other.overlay && picture == other.picture && (picture == 0 || ink == other.ink) && Arrays.equals(sides, other.sides);
    }

    public void setCorners(int value) {
        corners = value;
        changed();
    }

    public int[] cornerHeights() {
        return new int[] {(corners & 15) + 1, (corners >> 4 & 15) + 1, (corners >> 8 & 15) + 1, (corners >> 12 & 15) + 1};
    }

    /** Doors and beds keep both halves the same. */
    public void copyLook(CoverEntity from) {
        cover = from.cover;
        coverItem = from.coverItem.copy();
        dye = from.dye;
        design = from.design;
        overlay = from.overlay;
        picture = from.picture;
        ink = from.ink;
        for (int i = 0; i < 6; i++) {
            sides[i] = from.sides[i];
            sideItems[i] = from.sideItems[i].copy();
        }
        changed();
    }

    private Look make() {
        boolean plain = true;
        for (Side side : sides) {
            plain &= side.equals(Side.NONE);
        }
        return new Look(cover, dye, design, overlay, insert, corners, place, plain ? List.of() : List.of(sides), picture, ink);
    }

    public void changed() {
        look = make();
        setChanged();
        if (level != null) {
            if (level.isClientSide) {
                requestModelDataUpdate();
            }
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public ModelData getModelData() {
        return ModelData.builder().with(LOOK, look).build();
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeLook(tag);
    }

    private void writeLook(CompoundTag tag) {
        if (cover != null) {
            tag.put("cover", NbtUtils.writeBlockState(cover));
            tag.put("coverItem", coverItem.save(new CompoundTag()));
        }
        if (insert != null) {
            tag.put("insert", NbtUtils.writeBlockState(insert));
            tag.put("insertItem", insertItem.save(new CompoundTag()));
        }
        tag.putInt("dye", dye);
        tag.putInt("design", design);
        tag.putInt("overlay", overlay);
        tag.putInt("corners", corners);
        tag.putInt("place", place);
        if (picture > 0) {
            tag.putInt("picture", picture);
            tag.putInt("ink", ink);
        }
        CompoundTag all = new CompoundTag();
        for (Direction way : Direction.values()) {
            Side side = sides[way.ordinal()];
            if (!side.equals(Side.NONE)) {
                CompoundTag one = new CompoundTag();
                if (side.cover != null) {
                    one.put("cover", NbtUtils.writeBlockState(side.cover));
                    one.put("item", sideItems[way.ordinal()].save(new CompoundTag()));
                }
                if (side.dye >= 0) {
                    one.putInt("dye", side.dye);
                }
                all.put(way.getName(), one);
            }
        }
        if (!all.isEmpty()) {
            tag.put("sides", all);
        }
    }

    /** The part of the look that can go onto any other block. */
    CompoundTag writeCopy() {
        CompoundTag tag = new CompoundTag();
        writeLook(tag);
        for (String own : List.of("insert", "insertItem", "corners", "place")) {
            tag.remove(own);
        }
        return tag;
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        readLook(tag);
    }

    private void readLook(CompoundTag tag) {
        cover = readState(tag, "cover");
        coverItem = cover == null ? ItemStack.EMPTY : ItemStack.of(tag.getCompound("coverItem"));
        insert = readState(tag, "insert");
        insertItem = insert == null ? ItemStack.EMPTY : ItemStack.of(tag.getCompound("insertItem"));
        dye = tag.contains("dye") ? Math.max(-1, Math.min(15, tag.getInt("dye"))) : -1;
        design = Math.max(0, tag.getInt("design"));
        overlay = Math.max(0, tag.getInt("overlay"));
        picture = Math.max(0, Math.min(Flags.Pictured.PICTURES.size(), tag.getInt("picture")));
        ink = tag.contains("ink") ? tag.getInt("ink") & 15 : 15;
        corners = tag.contains("corners") ? tag.getInt("corners") & 0xFFFF : 0xFFFF;
        if (tag.contains("place")) { // else it was worked out just now, as the block was placed
            place = tag.getInt("place");
        }
        CompoundTag all = tag.getCompound("sides");
        for (Direction way : Direction.values()) {
            CompoundTag one = all.getCompound(way.getName());
            BlockState state = readState(one, "cover");
            sides[way.ordinal()] = state == null && !one.contains("dye") ? Side.NONE : new Side(state, one.contains("dye") ? Math.max(-1, Math.min(15, one.getInt("dye"))) : -1);
            sideItems[way.ordinal()] = state == null ? ItemStack.EMPTY : ItemStack.of(one.getCompound("item"));
        }
        look = make();
    }

    /** A block from a mod that is no longer installed reads as air, and then counts as no block at all. */
    private static BlockState readState(CompoundTag tag, String key) {
        if (!tag.contains(key)) {
            return null;
        }
        BlockState state = NbtUtils.readBlockState(BuiltInRegistries.BLOCK.asLookup(), tag.getCompound(key));
        return state.isAir() ? null : state;
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = new CompoundTag();
        writeLook(tag); // not the contents of a safe: those stay on the server
        return tag;
    }

    @Override
    public void onLoad() {
        super.onLoad();
        roof();
    }

    @Override
    public void setRemoved() {
        super.setRemoved();
        roof();
    }

    private void roof() {
        if (level != null && level.isClientSide && getBlockState().getBlock() instanceof BridgeParts.Roof) {
            BridgeParts.Roof.redraw(level, worldPosition);
        }
    }

    @Override
    public void handleUpdateTag(CompoundTag tag) {
        readUpdate(tag);
        refresh();
    }

    @Override
    public Packet<ClientGamePacketListener> getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }

    @Override
    public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet) {
        if (packet.getTag() != null) {
            readUpdate(packet.getTag());
            refresh();
        }
    }

    protected void readUpdate(CompoundTag tag) {
        readLook(tag);
    }

    private void refresh() {
        if (level != null && level.isClientSide) {
            requestModelDataUpdate();
            level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_ALL);
        }
    }

    @Override
    public String toString() {
        return look + " " + Arrays.toString(cornerHeights());
    }

    /** Same data, with its own type so that only sensors tick. */
    public static class Daylight extends CoverEntity {
        public Daylight(BlockPos pos, BlockState state) {
            super(Framewright.DAYLIGHT_ENTITY.get(), pos, state);
        }
    }
}
