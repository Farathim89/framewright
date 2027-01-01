package com.framewright;

import java.util.ArrayDeque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** Garage doors, gates and windows. Placed while sneaking, they fill the whole opening at once. */
public class PanelItem extends BlockItem {
    private static final int WIDEST = 32;
    private static final int MOST = 512;

    public PanelItem(Block block, Properties p) {
        super(block, p);
    }

    @Override
    public InteractionResult place(BlockPlaceContext context) {
        Player player = context.getPlayer();
        if (player == null || !player.isShiftKeyDown() || !context.canPlace()) {
            return super.place(context);
        }
        Level level = context.getLevel();
        BlockState state = getBlock().getStateForPlacement(context);
        Set<BlockPos> room = state == null ? Set.of() : opening(context, state.getValue(Panels.Panel.FACING).getClockWise());
        if (room.size() < 2) { // open to the outside, so there is nothing to fill
            return super.place(context);
        }
        ItemStack stack = context.getItemInHand();
        int have = player.getAbilities().instabuild ? Integer.MAX_VALUE : player.getInventory().countItem(this);
        if (have < room.size()) {
            if (!level.isClientSide) {
                player.displayClientMessage(Component.translatable("message.framewright.opening", room.size(), have), true);
            }
            return InteractionResult.FAIL;
        }
        if (!level.isClientSide) {
            int placed = 0;
            for (BlockPos pos : room) {
                // one by one in the normal way, so that protected land stays protected
                ItemStack one = new ItemStack(this);
                BlockPlaceContext here = BlockPlaceContext.at(new BlockPlaceContext(player, context.getHand(), one,
                    new BlockHitResult(context.getClickLocation(), context.getClickedFace(), pos, context.isInside())), pos, context.getClickedFace());
                if (level.mayInteract(player, pos) && player.mayUseItemAt(pos, context.getClickedFace(), one) && put(here, level, pos, state, player)) {
                    placed++;
                }
            }
            if (!player.getAbilities().instabuild) {
                take(player, stack, placed);
            }
            if (placed > 0) {
                Cover.sound(level, context.getClickedPos(), state.getSoundType());
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static boolean put(BlockPlaceContext context, Level level, BlockPos pos, BlockState state, Player player) {
        var before = net.minecraftforge.common.util.BlockSnapshot.create(level.dimension(), level, pos);
        if (!level.setBlock(pos, state, Block.UPDATE_ALL)) {
            return false;
        }
        if (net.minecraftforge.event.ForgeEventFactory.onBlockPlace(player, before, context.getClickedFace().getOpposite())) {
            before.restore(true, false);
            return false;
        }
        return true;
    }

    private void take(Player player, ItemStack first, int count) {
        int now = Math.min(count, first.getCount());
        first.shrink(now);
        int left = count - now;
        for (int i = 0; i < player.getInventory().getContainerSize() && left > 0; i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (stack.is(this)) {
                int part = Math.min(left, stack.getCount());
                stack.shrink(part);
                left -= part;
            }
        }
    }

    /** All free spots of the opening around the click, or nothing when it has no edge within reach. */
    private static Set<BlockPos> opening(BlockPlaceContext context, Direction side) {
        Level level = context.getLevel();
        BlockPos start = context.getClickedPos();
        Set<BlockPos> found = new LinkedHashSet<>();
        ArrayDeque<BlockPos> todo = new ArrayDeque<>(List.of(start));
        found.add(start);
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            for (Direction way : new Direction[] {Direction.UP, Direction.DOWN, side, side.getOpposite()}) {
                BlockPos next = at.relative(way);
                if (found.contains(next) || !level.isLoaded(next) || level.isOutsideBuildHeight(next)
                        || !level.getBlockState(next).canBeReplaced(BlockPlaceContext.at(context, next, context.getClickedFace()))) {
                    continue;
                }
                if (found.size() >= MOST || next.distManhattan(start) > WIDEST * 2 || Math.abs(next.getY() - start.getY()) > WIDEST) {
                    return Set.of();
                }
                found.add(next);
                todo.add(next);
            }
        }
        return found;
    }

    @Override
    public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
        super.appendHoverText(stack, level, lines, flag);
        lines.add(Component.translatable("item.framewright.panel.tip").withStyle(ChatFormatting.GRAY));
    }
}
