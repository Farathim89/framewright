package com.framewright;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

import net.minecraft.SharedConstants;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** What is written on both sides of a sign. The text is plain: it cannot carry commands. */
public class SignEntity extends CoverEntity {
    public static final int LINES = 4;
    public static final int LONGEST = 40;

    private final String[][] text = {empty(), empty()};
    private final int[] ink = {DyeColor.BLACK.getId(), DyeColor.BLACK.getId()};
    private boolean waxed;
    /** Who opened it last. Only they may change it, and only once. */
    private UUID writer;

    public SignEntity(BlockPos pos, BlockState state) {
        super(Framewright.SIGN_ENTITY.get(), pos, state);
    }

    private static String[] empty() {
        String[] out = new String[LINES];
        Arrays.fill(out, "");
        return out;
    }

    public List<String> text(boolean back) {
        return List.of(text[back ? 1 : 0]);
    }

    public DyeColor ink(boolean back) {
        return DyeColor.byId(ink[back ? 1 : 0]);
    }

    public boolean waxed() {
        return waxed;
    }

    boolean written() {
        return !text(false).stream().allMatch(String::isEmpty) || !text(true).stream().allMatch(String::isEmpty);
    }

    void wax() {
        waxed = true;
        changed();
    }

    void letWrite(Player player) {
        writer = player.getUUID();
    }

    private static String clean(String line) {
        String out = SharedConstants.filterText(line);
        return out.length() > LONGEST ? out.substring(0, LONGEST) : out;
    }

    private void set(int side, List<String> lines, int color) {
        for (int i = 0; i < LINES; i++) {
            text[side][i] = i < lines.size() ? clean(lines.get(i)) : "";
        }
        ink[side] = DyeColor.byId(color).getId();
    }

    /** What a player sent. Returns false when they may not write here. */
    public boolean write(Player player, boolean back, List<String> lines, int color) {
        if (waxed || !player.getUUID().equals(writer) || !player.mayBuild() || player.distanceToSqr(worldPosition.getCenter()) > 100) {
            return false;
        }
        writer = null;
        set(back ? 1 : 0, lines, color);
        changed();
        return true;
    }

    private void writeText(CompoundTag tag) {
        for (int side = 0; side < 2; side++) {
            CompoundTag one = new CompoundTag();
            ListTag lines = new ListTag();
            for (String line : text[side]) {
                lines.add(StringTag.valueOf(line));
            }
            one.put("lines", lines);
            one.putInt("ink", ink[side]);
            tag.put(side == 0 ? "front_text" : "back_text", one);
        }
        tag.putBoolean("waxed", waxed);
    }

    private void readText(CompoundTag tag) {
        for (int side = 0; side < 2; side++) {
            CompoundTag one = tag.getCompound(side == 0 ? "front_text" : "back_text");
            set(side, one.getList("lines", Tag.TAG_STRING).stream().map(Tag::getAsString).toList(), one.contains("ink") ? one.getInt("ink") : DyeColor.BLACK.getId());
        }
        waxed = tag.getBoolean("waxed");
    }

    @Override
    protected void saveAdditional(CompoundTag tag) {
        super.saveAdditional(tag);
        writeText(tag);
    }

    @Override
    public void load(CompoundTag tag) {
        super.load(tag);
        readText(tag);
    }

    @Override
    public CompoundTag getUpdateTag() {
        CompoundTag tag = super.getUpdateTag();
        writeText(tag);
        return tag;
    }

    @Override
    protected void readUpdate(CompoundTag tag) {
        super.readUpdate(tag);
        readText(tag);
    }

    /** May reach over to a thin post behind it. */
    @Override
    public AABB getRenderBoundingBox() {
        return new AABB(worldPosition).inflate(0.5);
    }
}
