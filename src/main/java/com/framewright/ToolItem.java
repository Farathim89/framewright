package com.framewright;

import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;

/** The hammer and the chisel. What they do is decided by the block they are used on, see {@link Cover}. */
public class ToolItem extends Item {
    public ToolItem(Properties properties) {
        super(properties);
    }

    /** Lets a sneaking player use the tool on a block, which vanilla would otherwise skip. */
    @Override
    public boolean doesSneakBypassUse(ItemStack stack, LevelReader level, BlockPos pos, Player player) {
        return true;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(getDescriptionId() + ".use").withStyle(ChatFormatting.GRAY));
        lines.add(Component.translatable(getDescriptionId() + ".sneak").withStyle(ChatFormatting.GRAY));
        if (stack.is(Framewright.CHISEL.get())) {
            lines.add(Component.translatable(getDescriptionId() + ".side").withStyle(ChatFormatting.GRAY));
        }
    }
}
