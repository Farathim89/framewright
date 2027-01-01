package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Cloth in the wind: a pole of any height, a flag on it, and a banner for walls. */
public final class Flags {
    private static final int TALL = 64;

    private Flags() {
    }

    /** What a picture can be painted on. The order never changes, as blocks only remember the number. */
    public interface Pictured {
        List<String> PICTURES = List.of("lion", "crown", "anchor", "pickaxes", "wheat", "swords", "tree", "tower", "ship", "fish", "star", "sun", "moon", "rose", "heart", "skull");
    }

    private static boolean pole(BlockState state) {
        return state.getBlock() instanceof Pole || state.getBlock() instanceof Flag;
    }

    private static int neighbours(BlockGetter level, BlockPos pos) {
        return (pole(level.getBlockState(pos.above())) ? Moving.ABOVE : 0) | (pole(level.getBlockState(pos.below())) ? Moving.BELOW : 0);
    }

    private static void stick(List<Shaped.Box> out, int place) {
        out.add(new Shaped.Box(6.5, 0, 6.5, 9.5, 16, 9.5));
        if ((place & Moving.BELOW) == 0) {
            out.add(new Shaped.Box(5, 0, 5, 11, 1.5, 11));
        }
    }

    private static void knob(List<Shaped.Box> out, int place) {
        if ((place & Moving.ABOVE) == 0) {
            out.add(new Shaped.Box(6, 16, 6, 10, 18.5, 10, Shaped.IRON));
            out.add(new Shaped.Box(7, 18.5, 7, 9, 19.5, 9, Shaped.IRON));
        }
    }

    public static class Pole extends Basic {
        public Pole(Properties p) {
            super(p);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return neighbours(level, pos);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            stick(out, place);
            knob(out, place);
            return out;
        }
    }

    /** A piece of the pole with a flag. Its front is where the flag flies to. */
    public static class Flag extends Basic.Turned implements Moving, Pictured {
        /** Square, three-cornered, or with two tails. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
        public static final IntegerProperty SIZE = IntegerProperty.create("size", 0, 2);
        private static final int[] LONG = {20, 30, 42};
        private static final int[] HIGH = {12, 18, 26};

        public Flag(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(SIZE, 1));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, SIZE);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Moving.Entity(pos, state);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return STILL | neighbours(level, pos);
        }

        @Override
        public int copies(BlockState state) {
            return 1;
        }

        @Override
        public double reach(BlockState state) {
            return 3;
        }

        @Override
        public boolean clothWears() {
            return true;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int which = place & WHICH;
            if (which == HELD || which == STILL) {
                stick(out, place);
                if (which == STILL) {
                    knob(out, place);
                }
            }
            if (which == HELD || which == PART) {
                double length = which == HELD ? 8 : LONG[state.getValue(SIZE)];
                double high = which == HELD ? 8 : HIGH[state.getValue(SIZE)];
                cloth(out, state.getValue(STYLE), length, high);
            }
            return out;
        }

        /** In strips, each of which takes part in the waves by itself. */
        private static void cloth(List<Box> out, int style, double length, double high) {
            double step = style == 0 ? 2 : 1;
            for (double d = 0; d < length; d += step) {
                double from = 6.5 - d;
                double far = (d + step / 2) / length;
                if (style == 1) {
                    double half = high / 2 * (1 - far);
                    out.add(new Box(8, 15 - high / 2 - half, from - step, 8, 15 - high / 2 + half, from, CLOTH));
                } else if (style == 2 && far > 0.65) {
                    double gap = high / 2 * (far - 0.65) / 0.35;
                    out.add(new Box(8, 15 - high / 2 + gap, from - step, 8, 15, from, CLOTH));
                    out.add(new Box(8, 15 - high, from - step, 8, 15 - high / 2 - gap, from, CLOTH));
                } else {
                    out.add(new Box(8, 15 - high, from - step, 8, 15, from, CLOTH));
                }
            }
        }

        @Override
        public Spot spot(BlockState state) {
            double length = LONG[state.getValue(SIZE)];
            double high = HIGH[state.getValue(SIZE)];
            return switch (state.getValue(STYLE)) {
                case 1 -> new Spot(8, 15 - high / 2, 6.5 - length * 0.29, high * 0.55, false);
                case 2 -> new Spot(8, 15 - high / 2, 6.5 - length * 0.36, high * 0.8, false);
                default -> new Spot(8, 15 - high / 2, 6.5 - length / 2, high * 0.85, false);
            };
        }

        private static double along(BlockState state, Vec3 p) {
            Direction way = state.getValue(FACING);
            return Math.max(0, (p.x - 0.5) * way.getStepX() + (p.z - 0.5) * way.getStepZ() - 0.09);
        }

        @Override
        public Vec3 wave(BlockState state, Vec3 p, double time) {
            double d = along(state, p);
            Direction side = state.getValue(FACING).getClockWise();
            double out = Math.min(1, d * 1.3) * (0.11 * Math.sin(d * 4 - time * 0.27) + 0.05 * Math.sin(d * 7 - time * 0.41 + p.y));
            return p.add(side.getStepX() * out, -0.035 * d * d + 0.02 * d * Math.sin(time * 0.13), side.getStepZ() * out);
        }

        @Override
        public float shade(BlockState state, Vec3 p, double time) {
            double d = along(state, p);
            return (float) (0.87 + 0.13 * Math.min(1, d * 1.3) * Math.cos(d * 4 - time * 0.27));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Block.box(5, 0, 5, 11, 16, 11);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getClockWise());
        }

        /** An empty hand turns it, and while sneaking it makes it bigger. */
        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                level.setBlock(pos, player.isShiftKeyDown() ? state.cycle(SIZE) : state.setValue(FACING, state.getValue(FACING).getClockWise()), Block.UPDATE_ALL);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    public enum Hold implements StringRepresentable {
        WALL, CEILING, FLOOR;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }
    }

    /** Hangs on a wall, below something, or on its own stand. */
    public static class Banner extends Basic.Turned implements Moving, Pictured {
        public static final EnumProperty<Hold> HOLD = EnumProperty.create("hold", Hold.class);
        /** Straight, pointed, or with two tails. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
        public static final IntegerProperty SIZE = IntegerProperty.create("size", 0, 2);
        private static final int[] LONG = {14, 28, 44};

        public Banner(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(HOLD, Hold.WALL).setValue(STYLE, 1).setValue(SIZE, 1));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(HOLD, STYLE, SIZE);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Moving.Entity(pos, state);
        }

        /** On something thin, such as a street light, one longer arm reaches its middle. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            Direction front = state.getValue(FACING);
            BlockPos behind = pos.relative(front.getOpposite());
            return STILL | (state.getValue(HOLD) == Hold.WALL && !level.getBlockState(behind).isFaceSturdy(level, behind, front) ? BACK : 0);
        }

        @Override
        public int copies(BlockState state) {
            return 1;
        }

        @Override
        public double reach(BlockState state) {
            return 3;
        }

        @Override
        public boolean clothWears() {
            return true;
        }

        private static double top(BlockState state) {
            return state.getValue(HOLD) == Hold.FLOOR ? 30 : 15;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int which = place & WHICH;
            Hold hold = which == HELD ? Hold.CEILING : state.getValue(HOLD);
            double top = which == HELD ? 15 : top(state);
            double z = hold == Hold.WALL ? 13 : 8;
            if (which == HELD || which == STILL) {
                out.add(new Box(1, top - 1, z - 0.7, 15, top + 0.5, z + 0.7));
                out.add(new Box(0.3, top - 1.3, z - 1, 1.3, top + 0.8, z + 1, IRON));
                out.add(new Box(14.7, top - 1.3, z - 1, 15.7, top + 0.8, z + 1, IRON));
                switch (hold) {
                    case WALL -> {
                        if ((place & BACK) != 0) {
                            out.add(new Box(7.2, top - 1, z + 0.7, 8.8, top + 0.4, 23, IRON));
                        } else {
                            out.add(new Box(3, top - 0.8, z + 0.7, 4, top + 0.2, 16, IRON));
                            out.add(new Box(12, top - 0.8, z + 0.7, 13, top + 0.2, 16, IRON));
                        }
                    }
                    case CEILING -> {
                        out.add(new Box(3, top + 0.5, z - 0.5, 4, 16, z + 0.5, IRON));
                        out.add(new Box(12, top + 0.5, z - 0.5, 13, 16, z + 0.5, IRON));
                    }
                    default -> {
                        out.add(new Box(7.2, 0, 8.7, 8.8, 32, 10.3));
                        out.add(new Box(5, 0, 6.5, 11, 1.5, 12.5));
                    }
                }
            }
            if (which == HELD || which == PART) {
                double high = which == HELD ? 13 : high(state);
                cloth(out, state.getValue(STYLE), top - 1, high, z);
            }
            return out;
        }

        private static double high(BlockState state) {
            double high = LONG[state.getValue(SIZE)];
            return state.getValue(HOLD) == Hold.FLOOR ? Math.min(26, high) : high;
        }

        @Override
        public Spot spot(BlockState state) {
            double straight = high(state) - (state.getValue(STYLE) == 0 ? 0 : 5);
            double size = Math.min(10.5, straight);
            return new Spot(8, top(state) - 1 - Math.min(straight / 2, size * 0.9), state.getValue(HOLD) == Hold.WALL ? 13 : 8, size, true);
        }

        private static void cloth(List<Box> out, int style, double top, double high, double z) {
            double end = style == 0 ? 0 : 6;
            for (double d = 0; d < high; ) {
                double step = d < high - end - 1e-6 ? Math.min(2, high - end - d) : 1;
                double part = end == 0 ? 0 : Math.max(0, (d + step / 2 - (high - end)) / end);
                double y1 = top - d;
                double y0 = y1 - step;
                if (part == 0) {
                    out.add(new Box(2, y0, z, 14, y1, z, CLOTH));
                } else if (style == 1) {
                    out.add(new Box(2 + 6 * part, y0, z, 14 - 6 * part, y1, z, CLOTH));
                } else {
                    out.add(new Box(2, y0, z, 8 - 6 * part, y1, z, CLOTH));
                    out.add(new Box(8 + 6 * part, y0, z, 14, y1, z, CLOTH));
                }
                d += step;
            }
        }

        @Override
        public Vec3 wave(BlockState state, Vec3 p, double time) {
            double d = Math.max(0, (top(state) - 1) / 16 - p.y);
            Direction front = state.getValue(FACING);
            double swing = Math.sin(time * 0.08 - d * 1.6);
            double out = d * (state.getValue(HOLD) == Hold.WALL ? 0.035 * (1 + swing) : 0.05 * swing) + 0.012 * Math.min(1, d * 2) * Math.sin(time * 0.15 + p.y * 5);
            return p.add(front.getStepX() * out, 0, front.getStepZ() * out);
        }

        @Override
        public float shade(BlockState state, Vec3 p, double time) {
            double d = Math.max(0, (top(state) - 1) / 16 - p.y);
            return (float) (0.93 + 0.07 * Math.min(1, d) * Math.cos(time * 0.08 - d * 1.6));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            if (state.getValue(HOLD) == Hold.FLOOR) {
                return Block.box(4, 0, 4, 12, 16, 12);
            }
            if (state.getValue(HOLD) == Hold.CEILING) {
                return state.getValue(FACING).getAxis() == Direction.Axis.Z ? Block.box(1, 0, 6.5, 15, 16, 9.5) : Block.box(6.5, 0, 1, 9.5, 16, 15);
            }
            return switch (state.getValue(FACING)) {
                case EAST -> Block.box(0, 0, 1, 4, 16, 15);
                case SOUTH -> Block.box(1, 0, 0, 15, 16, 4);
                case WEST -> Block.box(12, 0, 1, 16, 16, 15);
                default -> Block.box(1, 0, 12, 15, 16, 16);
            };
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face)
                : defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(HOLD, face == Direction.UP ? Hold.FLOOR : Hold.CEILING);
        }

        /** An empty hand makes it longer. */
        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                level.setBlock(pos, state.cycle(SIZE), Block.UPDATE_ALL);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    /** Poles and flags used on a pole go on at its top. */
    public static class Item extends Bridge.PartItem {
        public Item(Block block, Properties p) {
            super(block, p, block instanceof Pole ? 1 : 3);
        }

        @Override
        public InteractionResult place(BlockPlaceContext context) {
            BlockPos on = on(context);
            if (context.isSecondaryUseActive() || context.replacingClickedOnBlock() || !pole(context.getLevel().getBlockState(on))) {
                return super.place(context);
            }
            for (int i = 0; i < TALL && pole(context.getLevel().getBlockState(on)); i++) {
                on = on.above();
            }
            return put(context, on, Direction.UP);
        }
    }
}
