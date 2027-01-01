package com.framewright;

import java.util.ArrayList;
import java.util.List;

import com.framewright.Cover.Coverable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ScaffoldingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Scaffolding that can wear any block. It is a real {@link ScaffoldingBlock}, so other mods treat it like one; only
 * the parts that name the vanilla block are done again here. It holds on to any kind of scaffolding.
 */
public class Scaffold extends ScaffoldingBlock implements Coverable, Shaped {
    public Scaffold(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(Cover.GLOW);
    }

    private static boolean scaffold(BlockState state) {
        return state.getBlock() instanceof ScaffoldingBlock && state.hasProperty(DISTANCE);
    }

    /** Steps to the nearest piece that stands on something. 7 is too far to hold. */
    static int distance(BlockGetter level, BlockPos pos) {
        BlockState below = level.getBlockState(pos.below());
        int out = 7;
        if (scaffold(below)) {
            out = below.getValue(DISTANCE);
        } else if (below.isFaceSturdy(level, pos.below(), Direction.UP)) {
            return 0;
        }
        for (Direction side : Direction.Plane.HORIZONTAL) {
            BlockState beside = level.getBlockState(pos.relative(side));
            if (scaffold(beside)) {
                out = Math.min(out, beside.getValue(DISTANCE) + 1);
                if (out == 1) {
                    break;
                }
            }
        }
        return out;
    }

    private static boolean bottom(BlockGetter level, BlockPos pos, int distance) {
        return distance > 0 && !scaffold(level.getBlockState(pos.below()));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        BlockState usual = super.getStateForPlacement(context); // for the water
        int distance = distance(context.getLevel(), context.getClickedPos());
        return usual == null ? null : usual.setValue(DISTANCE, distance).setValue(BOTTOM, bottom(context.getLevel(), context.getClickedPos(), distance));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return super.updateShape(state, side, other, level, pos, otherPos);
    }

    @Override
    public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        int distance = distance(level, pos);
        BlockState now = state.setValue(DISTANCE, distance).setValue(BOTTOM, bottom(level, pos, distance));
        if (distance == 7) {
            level.destroyBlock(pos, true); // comes down as an item, cover and all
        } else if (now != state) {
            level.setBlock(pos, now, Block.UPDATE_ALL);
        }
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return distance(level, pos) < 7;
    }

    @Override
    public boolean isScaffolding(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return true;
    }

    @Override
    public boolean isLadder(BlockState state, LevelReader level, BlockPos pos, LivingEntity entity) {
        return true;
    }

    @Override
    public boolean joins() {
        return false;
    }

    @Override
    public List<Box> boxes(BlockState state, int place) {
        List<Box> out = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            double x = i % 2 == 0 ? 0 : 14;
            double z = i < 2 ? 0 : 14;
            out.add(new Box(x, 0, z, x + 2, 14, z + 2));
        }
        ring(out, 14);
        for (int x = 2; x < 14; x += 4) { // boards to stand on
            out.add(new Box(x + 0.5, 14.5, 2, x + 3.5, 15.9, 14));
        }
        if (state.getValue(BOTTOM)) {
            ring(out, 0);
        }
        return out;
    }

    private static void ring(List<Box> out, double y) {
        out.add(new Box(0, y, 0, 16, y + 2, 2));
        out.add(new Box(0, y, 14, 16, y + 2, 16));
        out.add(new Box(0, y, 2, 2, y + 2, 14));
        out.add(new Box(14, y, 2, 16, y + 2, 14));
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return Cover.use(state, level, pos, player, hand, hit);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return Cover.drops(state, params);
    }

    /** Used on the side of a scaffold, the next one goes on top; used on its top, or sneaking, it goes outwards. */
    public static class Item extends BlockItem {
        public Item(Block block, Properties p) {
            super(block, p);
        }

        @Override
        public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
            BlockPos pos = context.getClickedPos();
            Level level = context.getLevel();
            if (!level.getBlockState(pos).is(getBlock())) {
                return distance(level, pos) == 7 ? null : context;
            }
            Direction way = context.isSecondaryUseActive() ? context.isInside() ? context.getClickedFace().getOpposite() : context.getClickedFace()
                : context.getClickedFace() == Direction.UP ? context.getHorizontalDirection() : Direction.UP;
            BlockPos.MutableBlockPos at = pos.mutable().move(way);
            for (int out = 0; out < 7;) {
                if (!level.isClientSide && !level.isInWorldBounds(at)) {
                    return null;
                }
                BlockState there = level.getBlockState(at);
                if (!there.is(getBlock())) {
                    // nothing is put where it would only fall down again
                    return there.canBeReplaced(context) && distance(level, at) < 7 ? BlockPlaceContext.at(context, at, way) : null;
                }
                at.move(way);
                out += way.getAxis().isHorizontal() ? 1 : 0;
            }
            return null;
        }

        @Override
        protected boolean mustSurvive() {
            return false;
        }
    }
}
