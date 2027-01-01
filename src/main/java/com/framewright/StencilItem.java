package com.framewright;

import java.util.ArrayList;
import java.util.List;

import com.framewright.Cover.Coverable;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

/** Copies the whole look of one block to others, and pays for it from the player's inventory. */
public class StencilItem extends ToolItem {
    private static final String LOOK = "look";

    public StencilItem(Properties properties) {
        super(properties);
    }

    static InteractionResult use(Coverable block, BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, CoverEntity entity, ItemStack held) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown()) {
            CompoundTag look = entity.writeCopy();
            look.putBoolean("glow", state.hasProperty(Cover.GLOW) && state.getValue(Cover.GLOW));
            held.getOrCreateTag().put(LOOK, look);
            Cover.say(player, "copied");
            Cover.sound(level, pos, SoundType.WOOL);
            return InteractionResult.CONSUME;
        }
        CompoundTag look = held.hasTag() ? held.getTag().getCompound(LOOK) : new CompoundTag();
        if (look.isEmpty()) {
            Cover.say(player, "nothing_copied");
            return InteractionResult.CONSUME;
        }
        CoverEntity wanted = new CoverEntity(pos, state);
        wanted.load(look);
        if (!block.takesCover()) {
            wanted.clearCovers();
        }
        boolean glow = state.hasProperty(Cover.GLOW) && look.getBoolean("glow");
        BlockState next = state.hasProperty(Cover.GLOW) ? state.setValue(Cover.GLOW, glow) : state;
        if (next == state && wanted.sameLook(entity)) {
            return InteractionResult.CONSUME;
        }
        // what is on the block already counts towards the price
        List<ItemStack> back = Cover.looks(state, entity);
        List<ItemStack> price = new ArrayList<>();
        for (ItemStack need : Cover.looks(next, wanted)) {
            if (back.stream().noneMatch(s -> !s.isEmpty() && ItemStack.isSameItemSameTags(s, need) && take(s))) {
                price.add(need);
            }
        }
        if (!player.getAbilities().instabuild) {
            List<ItemStack> paid = new ArrayList<>();
            for (ItemStack need : price) {
                ItemStack from = find(player, need);
                if (from == null) {
                    paid.forEach(s -> Cover.giveBack(level, player, s));
                    player.displayClientMessage(Component.translatable("message.framewright.missing", need.getHoverName()), true);
                    return InteractionResult.CONSUME;
                }
                paid.add(from.split(1));
            }
            back.forEach(s -> Cover.giveBack(level, player, s));
        }
        entity.copyLook(wanted);
        if (next != state) {
            Cover.glow(block, level, pos, glow);
        }
        Cover.finish(block, level.getBlockState(pos), level, pos, entity);
        Cover.wear(held, player, hand);
        Cover.sound(level, pos, entity.cover() == null ? SoundType.WOOD : entity.cover().getSoundType());
        return InteractionResult.CONSUME;
    }

    private static boolean take(ItemStack stack) {
        stack.shrink(1);
        return true;
    }

    private static ItemStack find(Player player, ItemStack need) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!stack.isEmpty() && ItemStack.isSameItemSameTags(stack, need)) {
                return stack;
            }
        }
        return null;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        if (stack.hasTag() && stack.getTag().contains(LOOK)) {
            ItemStack cover = ItemStack.of(stack.getTag().getCompound(LOOK).getCompound("coverItem"));
            if (!cover.isEmpty()) {
                lines.add(Component.translatable("message.framewright.covered", cover.getHoverName()).withStyle(ChatFormatting.GOLD));
            }
        }
    }
}
