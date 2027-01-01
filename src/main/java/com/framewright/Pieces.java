package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.function.DoubleUnaryOperator;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Gutters, trim and the round things. */
public final class Pieces {
    private static final int PARTS = 8;

    private Pieces() {
    }

    private static double[] each(double[] along, DoubleUnaryOperator line) {
        double[] out = new double[along.length];
        for (int i = 0; i < out.length; i++) {
            out[i] = Math.max(0, Math.min(1, line.applyAsDouble(along[i])));
        }
        return out;
    }

    private static Shaped.Band band(Shaped.Lay lay, double[] along, DoubleUnaryOperator low, DoubleUnaryOperator high) {
        return new Shaped.Band(lay, along, each(along, low), each(along, high), 0, 1);
    }

    /** Points along a quarter circle, close together where it is steep. */
    private static double[] quarter() {
        double[] out = new double[PARTS + 1];
        for (int i = 0; i <= PARTS; i++) {
            out[i] = i == PARTS ? 1 : Math.sin(Math.PI / 2 * i / PARTS);
        }
        return out;
    }

    private static double[] even() {
        double[] out = new double[PARTS + 1];
        for (int i = 0; i <= PARTS; i++) {
            out[i] = i / (double) PARTS;
        }
        return out;
    }

    private static double[] backwards(double[] in) {
        double[] out = new double[in.length];
        for (int i = 0; i < in.length; i++) {
            out[i] = 1 - in[in.length - 1 - i];
        }
        return out;
    }

    private static double root(double v) {
        return Math.sqrt(Math.max(0, v));
    }

    /** A rain gutter under the edge of a roof. Joins its neighbours. */
    public static class Gutter extends Basic.Turned {
        public static final BooleanProperty LEFT = BooleanProperty.create("left");
        public static final BooleanProperty RIGHT = BooleanProperty.create("right");

        public Gutter(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(LEFT, false).setValue(RIGHT, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LEFT, RIGHT);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>(List.of(new Box(0, 8, 14, 16, 16, 16), new Box(0, 8, 6, 16, 10, 14), new Box(0, 8, 4, 16, 15, 6)));
            if (!state.getValue(LEFT)) {
                out.add(new Box(0, 10, 6, 2, 15, 14));
            }
            if (!state.getValue(RIGHT)) {
                out.add(new Box(14, 10, 6, 16, 15, 14));
            }
            return out;
        }

        private BlockState join(BlockState state, LevelAccessor level, BlockPos pos) {
            Direction right = state.getValue(FACING).getClockWise();
            return state.setValue(RIGHT, level.getBlockState(pos.relative(right)).is(this)).setValue(LEFT, level.getBlockState(pos.relative(right.getOpposite())).is(this));
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return join(state.setValue(FACING, state.getValue(FACING).getClockWise()), level, pos);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return join(super.getStateForPlacement(context), context.getLevel(), context.getClickedPos());
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return join(state, level, pos);
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return mirror == Mirror.NONE ? state : super.mirror(state, mirror).setValue(LEFT, state.getValue(RIGHT)).setValue(RIGHT, state.getValue(LEFT));
        }
    }

    /** A strip along one of the twelve edges of a block. */
    public static class Trim extends Basic {
        public static final IntegerProperty EDGE = IntegerProperty.create("edge", 0, 11);
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Trim(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(EDGE, 0).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(EDGE, STYLE);
        }

        /** The edge between two sides: its direction times 4, plus 1 and 2 when it lies at the far end of the other two. */
        static int edge(Direction a, Direction b) {
            int axis = 3 - a.getAxis().ordinal() - b.getAxis().ordinal();
            Direction first = a.getAxis().ordinal() < b.getAxis().ordinal() ? a : b;
            Direction second = first == a ? b : a;
            return axis * 4 + (first.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 1 : 0) + (second.getAxisDirection() == Direction.AxisDirection.POSITIVE ? 2 : 0);
        }

        static Direction[] sides(int edge) {
            Direction.Axis[] axes = Direction.Axis.values();
            int axis = edge / 4;
            Direction.Axis first = axes[axis == 0 ? 1 : 0];
            Direction.Axis second = axes[axis == 2 ? 1 : 2];
            return new Direction[] {Direction.get((edge & 1) == 1 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE, first),
                Direction.get((edge & 2) == 2 ? Direction.AxisDirection.POSITIVE : Direction.AxisDirection.NEGATIVE, second)};
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            return switch (state.getValue(STYLE)) {
                case 1 -> List.of(strip(state, 2, 2, 0));
                case 2 -> List.of(strip(state, 8, 2, 0), strip(state, 2, 8, 2), strip(state, 4, 4, 2));
                default -> List.of(strip(state, 4, 4, 0));
            };
        }

        /** Reaches so far along each of the two sides; the second number may start a little further in. */
        private static Box strip(BlockState state, double a, double b, double start) {
            int edge = state.getValue(EDGE);
            int axis = edge / 4;
            double[] low = new double[3];
            double[] high = {16, 16, 16};
            int first = axis == 0 ? 1 : 0;
            int second = axis == 2 ? 1 : 2;
            low[first] = (edge & 1) == 1 ? 16 - a : 0;
            high[first] = (edge & 1) == 1 ? 16 : a;
            low[second] = (edge & 2) == 2 ? 16 - b : start;
            high[second] = (edge & 2) == 2 ? 16 - start : b;
            return new Box(low[0], low[1], low[2], high[0], high[1], high[2]);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.cycle(EDGE);
            return next.getValue(EDGE) == 0 ? next.cycle(STYLE) : next;
        }

        /** Of the edges of the clicked side, the one nearest to the click. */
        static Direction near(BlockPlaceContext context) {
            Direction on = context.getClickedFace();
            Vec3 at = context.getClickLocation().subtract(Vec3.atCenterOf(context.getClickedPos()));
            Direction near = on.getAxis().isVertical() ? Direction.NORTH : Direction.DOWN;
            double best = -1;
            for (Direction side : Direction.values()) {
                double far = at.x * side.getStepX() + at.y * side.getStepY() + at.z * side.getStepZ();
                if (side.getAxis() != on.getAxis() && far > best) {
                    best = far;
                    near = side;
                }
            }
            return near;
        }

        /** Lies against the clicked side, along whichever of its edges is nearest to the click. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(EDGE, edge(context.getClickedFace().getOpposite(), near(context)));
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            Direction[] s = sides(state.getValue(EDGE));
            return state.setValue(EDGE, edge(rotation.rotate(s[0]), rotation.rotate(s[1])));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            Direction[] s = sides(state.getValue(EDGE));
            return state.setValue(EDGE, edge(mirror.mirror(s[0]), mirror.mirror(s[1])));
        }
    }

    /** A column or beam with a foot at each free end. */
    public static class Pillar extends Basic {
        public static final EnumProperty<Direction.Axis> AXIS = BlockStateProperties.AXIS;
        /** Another pillar follows at the low and at the high end. */
        public static final BooleanProperty LOW = BooleanProperty.create("low");
        public static final BooleanProperty HIGH = BooleanProperty.create("high");
        /** Round, slim round, eight-sided, square; then the same four without feet. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 7);

        public Pillar(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(AXIS, Direction.Axis.Y).setValue(LOW, false).setValue(HIGH, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(AXIS, LOW, HIGH, STYLE);
        }

        private static Lay lay(BlockState state) {
            return switch (state.getValue(AXIS)) {
                case X -> Lay.ROOF;
                case Y -> Lay.WALL;
                case Z -> Lay.BEAM;
            };
        }

        private static Band square(Lay lay, double half, double from, double to) {
            double a = 0.5 - half / 16;
            double b = 0.5 + half / 16;
            return new Band(lay, new double[] {a, b}, new double[] {a, a}, new double[] {b, b}, from / 16, to / 16);
        }

        private static Band round(Lay lay, double radius, int corners) {
            int half = corners / 2;
            double[] along = new double[half];
            double[] low = new double[half];
            double[] high = new double[half];
            for (int i = 0; i < half; i++) {
                double angle = Math.PI * (i + 0.5) / half;
                along[i] = 0.5 - Math.cos(angle) * radius / 16;
                low[i] = 0.5 - Math.sin(angle) * radius / 16;
                high[i] = 0.5 + Math.sin(angle) * radius / 16;
            }
            return new Band(lay, along, low, high, 0, 1);
        }

        @Override
        public List<Band> bands(BlockState state) {
            Lay lay = lay(state);
            int style = state.getValue(STYLE);
            List<Band> out = new ArrayList<>();
            out.add(switch (style % 4) {
                case 1 -> round(lay, 4, 12);
                case 2 -> round(lay, 6.5, 8);
                case 3 -> square(lay, 5, 0, 16);
                default -> round(lay, 6, 16);
            });
            if (style < 4) {
                double foot = style % 4 == 1 ? 6 : 8;
                if (!state.getValue(LOW)) {
                    out.add(square(lay, foot, 0, 2));
                    out.add(square(lay, foot - 1, 2, 4));
                }
                if (!state.getValue(HIGH)) {
                    out.add(square(lay, foot, 14, 16));
                    out.add(square(lay, foot - 1, 12, 14));
                }
            }
            return out;
        }

        private BlockState join(BlockState state, LevelAccessor level, BlockPos pos) {
            Direction up = Direction.get(Direction.AxisDirection.POSITIVE, state.getValue(AXIS));
            return state.setValue(HIGH, same(state, level.getBlockState(pos.relative(up)))).setValue(LOW, same(state, level.getBlockState(pos.relative(up.getOpposite()))));
        }

        private boolean same(BlockState state, BlockState other) {
            return other.is(this) && other.getValue(AXIS) == state.getValue(AXIS) && other.getValue(STYLE).equals(state.getValue(STYLE));
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return join(state.cycle(STYLE), level, pos);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState().setValue(AXIS, context.getClickedFace().getAxis());
            BlockState on = context.getLevel().getBlockState(context.getClickedPos().relative(context.getClickedFace().getOpposite()));
            if (on.is(this) && on.getValue(AXIS) == state.getValue(AXIS)) {
                state = state.setValue(STYLE, on.getValue(STYLE));
            }
            return join(state, context.getLevel(), context.getClickedPos());
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return join(state, level, pos);
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            Direction up = Direction.get(Direction.AxisDirection.POSITIVE, state.getValue(AXIS));
            return turned(state, rotation.rotate(up));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return turned(state, mirror.mirror(Direction.get(Direction.AxisDirection.POSITIVE, state.getValue(AXIS))));
        }

        private static BlockState turned(BlockState state, Direction up) {
            BlockState out = state.setValue(AXIS, up.getAxis());
            return up.getAxisDirection() == Direction.AxisDirection.POSITIVE ? out : out.setValue(LOW, state.getValue(HIGH)).setValue(HIGH, state.getValue(LOW));
        }
    }

    /** Half an arch, or a small whole one. */
    public static class Arch extends Basic.Turned {
        public static final BooleanProperty TOP = BooleanProperty.create("top");
        /** Half of a round arch, half of one with a flat crown, a whole arch one block wide. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Arch(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(TOP, true).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(TOP, STYLE);
        }

        @Override
        public boolean upsideDown(BlockState state) {
            return state.getValue(TOP);
        }

        @Override
        public List<Band> bands(BlockState state) {
            return List.of(switch (state.getValue(STYLE)) {
                case 1 -> band(Lay.ROOF, backwards(quarter()), z -> 0, z -> 0.25 + 0.75 * (1 - root(1 - (1 - z) * (1 - z))));
                case 2 -> {
                    double[] half = quarter();
                    double[] all = new double[PARTS * 2 + 1];
                    for (int i = 0; i <= PARTS; i++) {
                        all[PARTS + i] = 0.5 + half[i] / 2;
                        all[PARTS - i] = 0.5 - half[i] / 2;
                    }
                    yield band(Lay.ROOF, all, z -> 0, z -> 0.25 + 0.75 * (1 - root(1 - (2 * z - 1) * (2 * z - 1))));
                }
                default -> band(Lay.ROOF, backwards(quarter()), z -> 0, z -> 1 - root(1 - (1 - z) * (1 - z)));
            });
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.setValue(FACING, state.getValue(FACING).getClockWise());
            if (next.getValue(FACING) == Direction.NORTH) {
                next = next.cycle(STYLE);
                next = next.getValue(STYLE) == 0 ? next.cycle(TOP) : next;
            }
            return next;
        }

        /** The foot of the arch stands on the side the player looks at. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        }
    }

    /** Curved walls seen from above: small ones of one block, and the three pieces of a wall with a radius of two. */
    public static class RoundWall extends Basic.Turned {
        /** Round corner, hollow corner, thin curve, then corner, left and right piece of the big circle. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 5);

        public RoundWall(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public List<Band> bands(BlockState state) {
            double edge = Math.sqrt(3) - 1;
            return List.of(switch (state.getValue(STYLE)) {
                case 1 -> band(Lay.WALL, backwards(quarter()), x -> 0, x -> 1 - root(1 - (1 - x) * (1 - x)));
                case 2 -> band(Lay.WALL, thin(), x -> x > 0.75 ? 0 : root(0.5625 - x * x), x -> root(1 - x * x));
                case 3 -> band(Lay.WALL, scaled(edge), x -> 0, x -> x >= edge - 1e-9 ? 0 : root(4 - (1 + x) * (1 + x)) - 1);
                case 4 -> band(Lay.WALL, new double[] {0, edge, 0.8, 0.86, 0.91, 0.95, 0.98, 0.995, 1}, x -> 0, x -> root(4 - (1 + x) * (1 + x)));
                case 5 -> band(Lay.WALL, even(), x -> 0, x -> root(4 - x * x) - 1);
                default -> band(Lay.WALL, quarter(), x -> 0, x -> root(1 - x * x));
            });
        }

        private static double[] scaled(double to) {
            double[] out = even();
            for (int i = 0; i < out.length; i++) {
                out[i] *= to;
            }
            return out;
        }

        /** Points for both curves of the thin wall. */
        private static double[] thin() {
            double[] out = new double[13];
            for (int i = 0; i < 9; i++) {
                out[i] = 0.75 * Math.sin(Math.PI / 2 * i / 8);
            }
            out[9] = 0.83;
            out[10] = 0.924;
            out[11] = 0.981;
            out[12] = 1;
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.setValue(FACING, state.getValue(FACING).getClockWise());
            return next.getValue(FACING) == Direction.NORTH ? next.cycle(STYLE) : next;
        }

        /** The solid corner goes to the far side, as with the corner slopes. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, Blocks.cornerFacing(context));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            int style = state.getValue(STYLE);
            BlockState out = state.setValue(FACING, mirrorCorner(state.getValue(FACING), mirror));
            return mirror == Mirror.NONE || style < 4 ? out : out.setValue(STYLE, 9 - style);
        }
    }
}
