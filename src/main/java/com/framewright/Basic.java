package com.framewright;

import java.util.List;

import com.framewright.Cover.Coverable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A block of this mod that is not a kind of vanilla block, with its form given by {@link Shaped}. */
public class Basic extends Block implements Coverable, Shaped {
    public Basic(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(Cover.GLOW);
    }

    /** What an empty hand, or an item that does nothing here, sets off. */
    protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        return InteractionResult.PASS;
    }

    @Override
    public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
        return done != InteractionResult.PASS ? done : click(state, level, pos, player, hand, hit);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        return Cover.drops(state, params);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return Shaped.shape(state, around(level, pos, state));
    }

    /** Has a front that points north, east, south or west. */
    public static class Turned extends Basic {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

        public Turned(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING);
        }

        @Override
        public Direction front(BlockState state) {
            return state.getValue(FACING);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }

        /** Mirrors a block whose mass lies in a corner: with its front to the north that is the north-west one. */
        static Direction mirrorCorner(Direction facing, Mirror mirror) {
            if (mirror == Mirror.NONE) {
                return facing;
            }
            boolean even = facing == Direction.NORTH || facing == Direction.SOUTH;
            return (mirror == Mirror.FRONT_BACK) == even ? facing.getClockWise() : facing.getCounterClockWise();
        }
    }
}
