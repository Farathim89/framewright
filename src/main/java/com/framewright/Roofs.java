package com.framewright;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.StairsShape;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Roof pieces with other angles than 45 degrees. Corners form by themselves, as with stairs. */
public class Roofs extends Basic.Turned {
    /** How the height climbs towards the high side, in a low and a high piece. */
    public enum Pitch {
        /** Rises half a block over a whole one. */
        FLAT,
        /** Rises a whole block over half of one. */
        STEEP,
        /** A small 45 degree slope, on the floor or on a slab. */
        HALF;

        /** At 0 on the low side to 1 on the high side. */
        double height(double at, boolean high) {
            return switch (this) {
                case FLAT -> at / 2 + (high ? 0.5 : 0);
                case STEEP -> high ? Math.max(0, at * 2 - 1) : Math.min(1, at * 2);
                case HALF -> Math.max(0, at - 0.5) + (high ? 0.5 : 0);
            };
        }
    }

    public static final BooleanProperty TOP = BooleanProperty.create("top");
    public static final BooleanProperty HIGH = BooleanProperty.create("high");
    public static final EnumProperty<StairsShape> SHAPE = BlockStateProperties.STAIRS_SHAPE;
    public final Pitch pitch;
    private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

    public Roofs(Properties p, Pitch pitch) {
        super(p);
        this.pitch = pitch;
        registerDefaultState(defaultBlockState().setValue(TOP, false).setValue(HIGH, false).setValue(SHAPE, StairsShape.STRAIGHT));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(TOP, HIGH, SHAPE);
    }

    /** Height at a spot of the piece whose high side is to the north. */
    public double height(BlockState state, double x, double z) {
        boolean high = state.getValue(HIGH);
        double north = pitch.height(1 - z, high);
        return switch (state.getValue(SHAPE)) {
            case STRAIGHT -> north;
            case OUTER_LEFT -> Math.min(north, pitch.height(1 - x, high));
            case OUTER_RIGHT -> Math.min(north, pitch.height(x, high));
            case INNER_LEFT -> Math.max(north, pitch.height(1 - x, high));
            case INNER_RIGHT -> Math.max(north, pitch.height(x, high));
        };
    }

    @Override
    public boolean upsideDown(BlockState state) {
        return state.getValue(TOP);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapes.computeIfAbsent(state, s -> Blocks.steps((x, z) -> {
            double[] at = Blocks.unturn(s.getValue(FACING), x, z);
            return height(s, at[0], at[1]);
        }, s.getValue(TOP)));
    }

    @Override
    public Direction side(BlockState state, BlockPos pos, BlockHitResult hit) {
        return Blocks.slopeSide(pos, hit, state.getValue(TOP));
    }

    @Override
    public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
        BlockState next = state.setValue(FACING, state.getValue(FACING).getClockWise());
        if (next.getValue(FACING) == Direction.NORTH) {
            next = next.cycle(HIGH);
            next = next.getValue(HIGH) ? next : next.cycle(TOP);
        }
        return next.setValue(SHAPE, corner(next, level, pos));
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction facing = context.getHorizontalDirection();
        boolean top = Blocks.hanging(context);
        BlockState state = defaultBlockState().setValue(FACING, facing).setValue(TOP, top);
        BlockPos pos = context.getClickedPos();
        Level level = context.getLevel();
        // goes on where the piece next to it left off
        if (pitch == Pitch.FLAT) {
            state = state.setValue(HIGH, follows(state, level.getBlockState(pos.relative(facing.getOpposite())), false));
        } else if (pitch == Pitch.STEEP) {
            state = state.setValue(HIGH, follows(state, level.getBlockState(top ? pos.above() : pos.below()), false));
        }
        for (Direction side : new Direction[] {facing.getClockWise(), facing.getCounterClockWise()}) {
            BlockState beside = level.getBlockState(pos.relative(side));
            if (beside.is(this) && beside.getValue(TOP) == top) {
                state = state.setValue(HIGH, beside.getValue(HIGH));
            }
        }
        return state.setValue(SHAPE, corner(state, level, pos));
    }

    private boolean follows(BlockState state, BlockState other, boolean high) {
        return other.is(this) && other.getValue(FACING) == state.getValue(FACING) && other.getValue(TOP) == state.getValue(TOP) && other.getValue(HIGH) == high;
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return side.getAxis().isHorizontal() ? state.setValue(SHAPE, corner(state, level, pos)) : state;
    }

    private boolean alike(BlockState state, BlockState other) {
        return other.is(this) && other.getValue(TOP) == state.getValue(TOP) && other.getValue(HIGH) == state.getValue(HIGH);
    }

    /** The same rules as for stairs. */
    private StairsShape corner(BlockState state, BlockGetter level, BlockPos pos) {
        Direction facing = state.getValue(FACING);
        BlockState behind = level.getBlockState(pos.relative(facing));
        if (alike(state, behind)) {
            Direction way = behind.getValue(FACING);
            if (way.getAxis() != facing.getAxis() && free(state, level, pos, way.getOpposite())) {
                return way == facing.getCounterClockWise() ? StairsShape.OUTER_LEFT : StairsShape.OUTER_RIGHT;
            }
        }
        BlockState before = level.getBlockState(pos.relative(facing.getOpposite()));
        if (alike(state, before)) {
            Direction way = before.getValue(FACING);
            if (way.getAxis() != facing.getAxis() && free(state, level, pos, way)) {
                return way == facing.getCounterClockWise() ? StairsShape.INNER_LEFT : StairsShape.INNER_RIGHT;
            }
        }
        return StairsShape.STRAIGHT;
    }

    private boolean free(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
        BlockState other = level.getBlockState(pos.relative(side));
        return !alike(state, other) || other.getValue(FACING) != state.getValue(FACING);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        if (mirror == Mirror.NONE) {
            return state;
        }
        StairsShape shape = switch (state.getValue(SHAPE)) {
            case STRAIGHT -> StairsShape.STRAIGHT;
            case OUTER_LEFT -> StairsShape.OUTER_RIGHT;
            case OUTER_RIGHT -> StairsShape.OUTER_LEFT;
            case INNER_LEFT -> StairsShape.INNER_RIGHT;
            case INNER_RIGHT -> StairsShape.INNER_LEFT;
        };
        return super.mirror(state, mirror).setValue(SHAPE, shape);
    }
}
