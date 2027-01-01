package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** For parks and gardens: fountain, bench, planter, hedge and an arch to walk through. */
public final class Park {
    private Park() {
    }

    /** Which of the eight blocks around are the same kind: 1 north, 2 east, 4 south, 8 west, then the corners north-east, south-east, south-west, north-west. */
    private static int ring(Block block, BlockGetter level, BlockPos pos) {
        int out = 0;
        for (int i = 0; i < 4; i++) {
            Direction way = Direction.from2DDataValue(i + 2 & 3); // north, east, south, west
            if (level.getBlockState(pos.relative(way)).is(block)) {
                out |= 1 << i;
            }
            if (level.getBlockState(pos.relative(way).relative(way.getClockWise())).is(block)) {
                out |= 16 << i;
            }
        }
        return out;
    }

    /** A rim along every side without a neighbour, and a post where only the corner is missing. */
    private static void rim(List<Shaped.Box> out, int ring, double y0, double y1, double deep, double over) {
        boolean n = (ring & 1) != 0;
        boolean e = (ring & 2) != 0;
        boolean s = (ring & 4) != 0;
        boolean w = (ring & 8) != 0;
        double far = 16 - deep;
        double x0 = w ? 0 : deep;
        double x1 = e ? 16 : far;
        if (!n) {
            out.add(new Shaped.Box(w ? 0 : -over, y0, -over, e ? 16 : 16 + over, y1, deep));
        }
        if (!s) {
            out.add(new Shaped.Box(w ? 0 : -over, y0, far, e ? 16 : 16 + over, y1, 16 + over));
        }
        if (!w) {
            out.add(new Shaped.Box(-over, y0, n ? 0 : deep, deep, y1, s ? 16 : far));
        }
        if (!e) {
            out.add(new Shaped.Box(far, y0, n ? 0 : deep, 16 + over, y1, s ? 16 : far));
        }
        if (n && e && (ring & 16) == 0) {
            out.add(new Shaped.Box(far, y0, 0, x1, y1, deep));
        }
        if (e && s && (ring & 32) == 0) {
            out.add(new Shaped.Box(far, y0, far, x1, y1, 16));
        }
        if (s && w && (ring & 64) == 0) {
            out.add(new Shaped.Box(x0, y0, far, deep, y1, 16));
        }
        if (w && n && (ring & 128) == 0) {
            out.add(new Shaped.Box(x0, y0, 0, deep, y1, deep));
        }
    }

    /** Basins beside each other become one, of any size. A redstone signal turns the water off. */
    public static class Fountain extends Basic {
        /** Only the basin, a jet, a bowl, or two bowls. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);
        public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
        private static final int LEVEL = 6;
        /** How high a jet is at every step outwards. */
        private static final double[] ARC = {27, 27.5, 26.5, 23.5, 18, 6};

        public Fountain(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 1).setValue(POWERED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, POWERED);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return ring(this, level, pos);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            boolean runs = !state.getValue(POWERED);
            boolean room = (place & 15) == 15; // in the middle of a big basin everything is wider
            out.add(new Box(0, 0, 0, 16, 2, 16));
            rim(out, place, 2, 7.5, 2, 0);
            rim(out, place, 7.5, 9, 3, 0.5);
            out.add(new Box(0, LEVEL, 0, 16, LEVEL, 16, WATER));
            switch (state.getValue(STYLE)) {
                case 1 -> {
                    out.add(Lights.middle(8, 2, 8, 4, 5, FRAME));
                    out.add(Lights.middle(8, 7, 8, 2, 2, IRON));
                    if (runs) {
                        out.add(Lights.middle(8, 9, 8, 1.4, 18, FLOW));
                        double step = room ? 2 : 1;
                        for (int i = 1; i < ARC.length; i++) {
                            double a = (i - 1) * step + 0.7;
                            double b = a + step;
                            double top = Math.max(ARC[i - 1], ARC[i]) + 0.5;
                            double low = i == ARC.length - 1 ? LEVEL : Math.min(ARC[i - 1], ARC[i]) - 0.5;
                            out.add(new Box(8 + a, low, 7.5, 8 + b, top, 8.5, FLOW));
                            out.add(new Box(8 - b, low, 7.5, 8 - a, top, 8.5, FLOW));
                            out.add(new Box(7.5, low, 8 + a, 8.5, top, 8 + b, FLOW));
                            out.add(new Box(7.5, low, 8 - b, 8.5, top, 8 - a, FLOW));
                        }
                    }
                }
                case 2 -> {
                    out.add(Lights.middle(8, 2, 8, 6, 2, FRAME));
                    out.add(Lights.middle(8, 4, 8, 3.5, 14, FRAME));
                    bowl(out, room ? 10 : 5, 18, LEVEL, runs);
                }
                case 3 -> {
                    out.add(Lights.middle(8, 2, 8, 7, 2, FRAME));
                    out.add(Lights.middle(8, 4, 8, 4.5, 14, FRAME));
                    bowl(out, room ? 12 : 5, 18, LEVEL, runs);
                    out.add(Lights.middle(8, 18, 8, 3, 12, FRAME));
                    bowl(out, room ? 7 : 3.5, 30, 20, runs);
                }
                default -> {
                }
            }
            return out;
        }

        /** With water that runs over its edge. */
        private static void bowl(List<Box> out, double half, double y, double down, boolean runs) {
            out.add(Lights.middle(8, y - 1.5, 8, half * 1.2, 1.5, FRAME));
            out.add(Lights.middle(8, y, 8, half * 2 - 1, 1, FRAME));
            double a = 8 - half;
            double b = 8 + half;
            out.add(new Box(a, y + 1, a, b, y + 2.5, a + 1));
            out.add(new Box(a, y + 1, b - 1, b, y + 2.5, b));
            out.add(new Box(a, y + 1, a + 1, a + 1, y + 2.5, b - 1));
            out.add(new Box(b - 1, y + 1, a + 1, b, y + 2.5, b - 1));
            out.add(new Box(a + 1, y + 2.2, a + 1, b - 1, y + 2.2, b - 1, WATER));
            if (runs) {
                double from = a + half * 0.25;
                double to = b - half * 0.25;
                out.add(new Box(from, down, a - 0.4, to, y + 2.7, a - 0.1, FLOW));
                out.add(new Box(from, down, b + 0.1, to, y + 2.7, b + 0.4, FLOW));
                out.add(new Box(a - 0.4, down, from, a - 0.1, y + 2.7, to, FLOW));
                out.add(new Box(b + 0.1, down, from, b + 0.4, y + 2.7, to, FLOW));
                out.add(Lights.middle(8, y + 2.2, 8, 1.4, 3, FLOW));
            }
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockPos pos = context.getClickedPos();
            // pieces that make a basin bigger have no jet of their own
            boolean first = (ring(this, context.getLevel(), pos) & 15) == 0;
            return defaultBlockState().setValue(STYLE, first ? 1 : 0).setValue(POWERED, context.getLevel().hasNeighborSignal(pos));
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            super.neighborChanged(state, level, pos, block, from, moving);
            boolean powered = !level.isClientSide && level.hasNeighborSignal(pos);
            if (!level.isClientSide && powered != state.getValue(POWERED)) {
                level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (state.getValue(STYLE) == 0 || state.getValue(POWERED)) {
                return;
            }
            double far = (ring(this, level, pos) & 15) == 15 ? 0.7 : 0.32;
            for (int i = 0; i < 2; i++) {
                double turn = random.nextDouble() * Math.PI * 2;
                level.addParticle(ParticleTypes.SPLASH, pos.getX() + 0.5 + Math.cos(turn) * far, pos.getY() + 0.42, pos.getZ() + 0.5 + Math.sin(turn) * far, 0, 0.05, 0);
            }
            if (random.nextInt(24) == 0) {
                level.playLocalSound(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5, SoundEvents.WATER_AMBIENT, SoundSource.BLOCKS, 0.3F + random.nextFloat() * 0.2F, 0.9F + random.nextFloat() * 0.3F, false);
            }
        }
    }

    private static final int LEFT = 1;
    private static final int RIGHT = 2;
    private static final int UP = 4;
    private static final int DOWN = 8;

    /** With the front to the north, the low end of x is to the west. */
    static int row(Basic.Turned block, BlockGetter level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(Basic.Turned.FACING);
        BlockState west = level.getBlockState(pos.relative(front.getCounterClockWise()));
        BlockState east = level.getBlockState(pos.relative(front.getClockWise()));
        return (west.is(block) && west.getValue(Basic.Turned.FACING) == front ? LEFT : 0) | (east.is(block) && east.getValue(Basic.Turned.FACING) == front ? RIGHT : 0);
    }

    /** Takes over the direction and look of the one it is put beside. */
    static BlockState beside(Basic.Turned block, BlockPlaceContext context, IntegerProperty style) {
        Direction look = context.getHorizontalDirection();
        for (Direction way : new Direction[] {look.getClockWise(), look.getCounterClockWise(), look, look.getOpposite()}) {
            BlockState near = context.getLevel().getBlockState(context.getClickedPos().relative(way));
            if (near.is(block) && near.getValue(Basic.Turned.FACING).getAxis() != way.getAxis()) {
                return block.defaultBlockState().setValue(Basic.Turned.FACING, near.getValue(Basic.Turned.FACING)).setValue(style, near.getValue(style));
            }
        }
        return null;
    }

    /** A chair that goes on to the sides. */
    public static class ParkBench extends Furniture.Chair {
        public ParkBench(Properties p) {
            super(p);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return row(this, level, pos, state);
        }

        /** Slats on iron, all wood, without a back, or on stone blocks. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            for (double z : new double[] {2, 5.4, 8.8}) {
                out.add(new Box(0, 7.5, z, 16, 9, z + 2.9));
            }
            if (style != 2) {
                out.add(new Box(0, 10.5, 13, 16, 13, 14));
                out.add(new Box(0, 14, 13.4, 16, 16.5, 14.4));
            }
            for (boolean left : new boolean[] {true, false}) {
                if ((place & (left ? LEFT : RIGHT)) != 0) {
                    continue; // only the ends have legs and arms
                }
                double x = left ? 1 : 13.5;
                if (style == 3) {
                    out.add(new Box(left ? 0.5 : 10.5, 0, 2.5, left ? 5.5 : 15.5, 7.5, 13));
                    out.add(new Box(x, 7.5, 13.9, x + 1.5, 16, 15));
                    continue;
                }
                int tex = style == 1 ? FRAME : IRON;
                out.add(new Box(x, 0, 2.5, x + 1.5, 7.5, 4, tex));
                out.add(new Box(x, 0, 11.5, x + 1.5, 7.5, 13, tex));
                out.add(new Box(x, 6.5, 4, x + 1.5, 7.5, 11.5, tex));
                if (style != 2) {
                    out.add(new Box(x, 7.5, 11.8, x + 1.5, 16, 13.4, tex));
                    out.add(new Box(x, 9, 2.8, x + 1.5, 12, 4, tex));
                    out.add(new Box(x - 0.2, 12, 2.3, x + 1.7, 13, 11.8, tex));
                }
            }
            return out;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState same = context.isSecondaryUseActive() ? null : beside(this, context, STYLE);
            return same == null ? super.getStateForPlacement(context) : same;
        }
    }

    /** Earth in a box, with a plant. Joins its neighbours to beds of any size. */
    public static class Planter extends Basic {
        /** A box, a low edge, or a box on feet. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Planter(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return ring(this, level, pos);
        }

        /** How high the earth is, in pixels. */
        public static int soil(BlockState state) {
            return state.getValue(STYLE) == 1 ? 3 : 10;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int top = soil(state);
            switch (state.getValue(STYLE)) {
                case 1 -> rim(out, place, 0, 5, 2, 0);
                case 2 -> {
                    rim(out, place, 2.5, 11, 1.5, 0);
                    out.add(new Box(0, 1.5, 0, 16, 2.5, 16));
                    for (double x : new double[] {1, 12.5}) {
                        for (double z : new double[] {1, 12.5}) {
                            out.add(new Box(x, 0, z, x + 2.5, 1.5, z + 2.5, IRON));
                        }
                    }
                }
                default -> {
                    rim(out, place, 0, 10.5, 1.5, 0);
                    rim(out, place, 10.5, 12, 2, 0.5);
                }
            }
            double low = state.getValue(STYLE) == 2 ? 2.5 : 0;
            double in = 1.5;
            out.add(new Box((place & 8) != 0 ? 0 : in, low, (place & 1) != 0 ? 0 : in, (place & 2) != 0 ? 16 : 16 - in, top, (place & 4) != 0 ? 16 : 16 - in, SOIL));
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            for (Direction way : Direction.Plane.HORIZONTAL) {
                BlockState near = context.getLevel().getBlockState(context.getClickedPos().relative(way));
                if (near.is(this)) {
                    return defaultBlockState().setValue(STYLE, near.getValue(STYLE));
                }
            }
            return defaultBlockState();
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return Blocks.Pot.plant(level, pos, player, hand);
        }
    }

    /** Grows together with its neighbours. Green until another block covers it. */
    public static class Hedge extends Basic {
        /** High, low, cut to a ball, or to a cone. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);

        public Hedge(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return ring(this, level, pos) & 15 | (level.getBlockState(pos.above()).is(this) ? 16 : 0);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            if (style > 1) {
                out.add(Lights.middle(8, 0, 8, 2, 3, FRAME));
                for (int i = 0; i < 9; i++) {
                    double part = (i + 0.5) / 9;
                    double half = style == 2 ? 7 * Math.sqrt(1 - Math.pow(part * 2 - 1, 2) * 0.9) : 7 * (1 - part) + 0.8;
                    double high = (style == 2 ? 13 : 21) / 9.0;
                    double y = 2 + i * high;
                    out.add(new Box(8 - half, y, 8 - half * 0.7, 8 + half, y + high, 8 + half * 0.7, LEAF));
                    out.add(new Box(8 - half * 0.7, y + 0.01, 8 - half, 8 + half * 0.7, y + high - 0.01, 8 + half, LEAF));
                }
                return out;
            }
            double top = style == 1 ? 10 : 16;
            boolean n = (place & 1) != 0;
            boolean e = (place & 2) != 0;
            boolean s = (place & 4) != 0;
            boolean w = (place & 8) != 0;
            out.add(new Box(w ? 0 : 2, 0, 2, e ? 16 : 14, top, 14, LEAF));
            if (n) {
                out.add(new Box(2, 0, 0, 14, top, 2, LEAF));
            }
            if (s) {
                out.add(new Box(2, 0, 14, 14, top, 16, LEAF));
            }
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    /** An open frame one walks through. Stacked it grows higher, beside each other wider, and one behind the other it is a tunnel. */
    public static class GardenArch extends Basic.Turned {
        /** Bare, with leaves, or with roses. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public GardenArch(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 2));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return row(this, level, pos, state) | (level.getBlockState(pos.above()).is(this) ? UP : 0) | (level.getBlockState(pos.below()).is(this) ? DOWN : 0);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            boolean roof = (place & UP) == 0;
            int green = style == 1 ? IVY : ROSES;
            for (boolean left : new boolean[] {true, false}) {
                boolean end = (place & (left ? LEFT : RIGHT)) == 0;
                double high = roof ? 7 : 16;
                if (end) {
                    for (double z : new double[] {1.5, 13}) {
                        out.add(side(left, 0, 0, z, 1.5, high, z + 1.5, FRAME));
                    }
                    for (double y = 2; y < high; y += 5) {
                        out.add(side(left, 0.3, y, 3, 1.2, y + 1, 13, FRAME));
                    }
                    if (style > 0) {
                        out.add(side(left, 0.1, 0, 3.5, 1.4, high, 6.5, green));
                        out.add(side(left, 0.1, 0, 9.5, 1.4, high, 12.5, green));
                        out.add(side(left, 0.1, (place & DOWN) != 0 ? 0 : 5, 6.5, 1.4, high, 9.5, green));
                    }
                }
                if (!roof) {
                    continue;
                }
                double[][] bow = end ? new double[][] {{0, 7, 1.5, 10}, {1, 9.5, 3, 12}, {2.5, 11.5, 5, 13.5}, {4.5, 13, 8, 14.5}} : new double[][] {{0, 13, 8, 14.5}};
                for (double[] b : bow) {
                    for (double z : new double[] {1.5, 13}) {
                        out.add(side(left, b[0], b[1], z, b[2], b[3], z + 1.5, FRAME));
                    }
                    out.add(side(left, b[0] + 0.3, b[3] - 1, 0, b[2] - 0.3, b[3] - 0.2, 16, FRAME));
                    if (style > 0) {
                        out.add(side(left, b[0], b[3] - 0.2, 2, b[2], b[3] + 1.1, 14, green));
                    }
                }
            }
            return out;
        }

        private static Box side(boolean left, double x0, double y0, double z0, double x1, double y1, double z1, int tex) {
            return left ? new Box(x0, y0, z0, x1, y1, z1, tex) : new Box(16 - x1, y0, z0, 16 - x0, y1, z1, tex);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            if (!context.isSecondaryUseActive()) {
                for (Direction way : new Direction[] {Direction.DOWN, Direction.UP, Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST}) {
                    BlockState near = context.getLevel().getBlockState(context.getClickedPos().relative(way));
                    if (near.is(this)) {
                        return near.setValue(Cover.GLOW, false);
                    }
                }
            }
            return super.getStateForPlacement(context);
        }

        /** Used on an arch it goes on at the top, and while sneaking on the side that is clicked. */
        public static class Item extends Bridge.PartItem {
            public Item(Block block, Properties p) {
                super(block, p, 3);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                BlockPos on = on(context);
                if (context.isSecondaryUseActive() || context.replacingClickedOnBlock() || !(level.getBlockState(on).getBlock() instanceof GardenArch)) {
                    return super.place(context);
                }
                for (int i = 0; i < 64 && level.getBlockState(on).getBlock() instanceof GardenArch; i++) {
                    on = on.above();
                }
                return put(context, on, Direction.UP);
            }
        }
    }
}
