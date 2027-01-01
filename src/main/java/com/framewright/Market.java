package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** For markets and shops: awning, counter, display stand and a barrel that shows what is in it. */
public final class Market {
    private static final int LEFT = 1;
    private static final int RIGHT = 2;
    private static final int FRONT = 4;

    private Market() {
    }

    /** Cloth that slopes down from a wall, one or two blocks deep and of any width. */
    public static class Awning extends Basic.Turned {
        /** The lower half, in front of another. */
        public static final BooleanProperty FAR = BooleanProperty.create("far");
        /** Stripes with a wavy edge, stripes with a straight edge, one colour with a wavy and with a straight edge. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);

        public Awning(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FAR, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FAR, STYLE);
        }

        @Override
        public boolean hasCloth() {
            return true;
        }

        @Override
        public boolean clothWears() {
            return true;
        }

        private boolean same(BlockState state, BlockState other) {
            return other.is(this) && other.getValue(FACING) == state.getValue(FACING);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            BlockState front = level.getBlockState(pos.relative(state.getValue(FACING)));
            return Park.row(this, level, pos, state) | (!state.getValue(FAR) && same(state, front) && front.getValue(FAR) ? FRONT : 0);
        }

        private static double wall(BlockState state) {
            return state.getValue(FAR) ? 9 : 15.2;
        }

        @Override
        public List<Band> bands(BlockState state) {
            List<Band> out = new ArrayList<>();
            double back = wall(state) / 16;
            double front = back - 6.2 / 16;
            double thick = 0.6 / 16;
            boolean stripes = state.getValue(STYLE) < 2;
            for (int i = 0; i < (stripes ? 4 : 1); i++) {
                out.add(new Band(Lay.ROOF, new double[] {0, 1}, new double[] {front - thick, back - thick}, new double[] {front, back},
                    stripes ? i / 4.0 : 0, stripes ? (i + 1) / 4.0 : 1, i % 2 == 0 ? CLOTH : CANVAS));
            }
            return out;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            double front = wall(state) - 6.2;
            int style = state.getValue(STYLE);
            if ((place & FRONT) == 0) { // the edge that hangs down
                for (int i = 0; i < 8; i++) {
                    double low = front - (style % 2 == 1 ? 4 : i % 2 == 0 ? 3.6 : 4.6);
                    out.add(new Box(i * 2, low, 0, i * 2 + 2, front, 0.5, style > 1 || i / 2 % 2 == 0 ? CLOTH : CANVAS));
                }
                out.add(new Box(0, front - 1.2, 0.5, 16, front - 0.6, 1.1, IRON));
            }
            for (boolean left : new boolean[] {true, false}) {
                if ((place & (left ? LEFT : RIGHT)) == 0) {
                    double x = left ? 0.3 : 15;
                    out.add(new Box(x, front - 1.2, 0.5, x + 0.7, front - 0.5, 16, IRON));
                }
            }
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        /** Beside another it goes on the same way, and in front of one it becomes the lower half. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            if (!context.isSecondaryUseActive()) {
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    BlockState near = level.getBlockState(pos.relative(way));
                    if (near.is(this) && near.getValue(FACING).getAxis() != way.getAxis()) {
                        return near.setValue(Cover.GLOW, false);
                    }
                }
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    BlockState near = level.getBlockState(pos.relative(way));
                    if (near.is(this) && near.getValue(FACING) == way.getOpposite() && !near.getValue(FAR)) {
                        return near.setValue(Cover.GLOW, false).setValue(FAR, true);
                    }
                }
            }
            Direction face = context.getClickedFace();
            return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face) : super.getStateForPlacement(context);
        }

        /** Used on an awning it goes on beside it near its ends, and in front of it elsewhere. */
        public static class Item extends Bridge.PartItem {
            public Item(Block block, Properties p) {
                super(block, p, 3);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                BlockPos on = on(context);
                BlockState state = level.getBlockState(on);
                if (context.isSecondaryUseActive() || context.replacingClickedOnBlock() || !(state.getBlock() instanceof Awning)) {
                    return super.place(context);
                }
                Direction front = state.getValue(FACING);
                Direction side = front.getClockWise();
                double x = (context.getClickLocation().x - on.getX() - 0.5) * side.getStepX() + (context.getClickLocation().z - on.getZ() - 0.5) * side.getStepZ();
                Direction way = Math.abs(x) < 0.25 && !state.getValue(FAR) && level.getBlockState(on.relative(front)).canBeReplaced(context) ? front : x > 0 ? side : side.getOpposite();
                return put(context, on.relative(way), way);
            }
        }
    }

    /** Four things lie on it for all to see. Neighbours become one long counter. */
    public static class Counter extends Furniture.Shelf {
        public Counter(Properties p) {
            super(p);
        }

        @Override
        public int size() {
            return 4;
        }

        @Override
        public boolean hasCloth() {
            return true;
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return Park.row(this, level, pos, state);
        }

        /** Boards, a cloth that hangs over the front, or a tray with an edge. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            boolean left = (place & LEFT) == 0;
            boolean right = (place & RIGHT) == 0;
            out.add(new Box(0, 12.5, 0, 16, 14, 16));
            out.add(new Box(0, 2, 2, 16, 12.5, 3));
            out.add(new Box(0, 0, 2.5, 16, 2, 3.5));
            out.add(new Box(0, 5, 3, 16, 6, 15)); // a board inside for the one who sells
            for (boolean low : new boolean[] {true, false}) {
                if (low ? left : right) {
                    out.add(new Box(low ? 0.5 : 14.5, 0, 3, low ? 1.5 : 15.5, 12.5, 15));
                }
            }
            if (style == 0) {
                for (double x = 1; x < 16; x += 5) {
                    out.add(new Box(x, 3, 1.3, x + 4, 11.5, 2));
                }
            } else if (style == 1) {
                out.add(new Box(0, 14, 0, 16, 14.3, 16, CLOTH));
                for (int i = 0; i < 8; i++) {
                    out.add(new Box(i * 2, i % 2 == 0 ? 8 : 7, -0.3, i * 2 + 2, 14.3, 0, CLOTH));
                }
            } else {
                for (double x = 1; x < 16; x += 5) {
                    out.add(new Box(x, 3, 1.3, x + 4, 11.5, 2));
                }
                out.add(new Box(0, 14, 0, 16, 16, 1));
                out.add(new Box(0, 14, 15, 16, 16, 16));
                out.add(new Box(0, 14, 7.5, 16, 15.5, 8.5));
                if (left) {
                    out.add(new Box(0, 14, 1, 1, 16, 15));
                }
                if (right) {
                    out.add(new Box(15, 14, 1, 16, 16, 15));
                }
            }
            return out;
        }

        /** 0 and 1 at the front from left to right, 2 and 3 behind them. */
        @Override
        public int which(BlockState state, BlockPos pos, Vec3 hit) {
            double[] at = Blocks.unturn(state.getValue(FACING), hit.x - pos.getX(), hit.z - pos.getZ());
            return (at[0] > 0.5 ? 1 : 0) + (at[1] > 0.5 ? 2 : 0);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState same = context.isSecondaryUseActive() ? null : Park.beside(this, context, STYLE);
            return same == null ? super.getStateForPlacement(context) : same;
        }
    }

    /** One thing that turns slowly. */
    public static class Stand extends Furniture.Shelf {
        private static final double[] TOP = {12, 11, 8};

        public Stand(Properties p) {
            super(p);
        }

        @Override
        public int size() {
            return 1;
        }

        @Override
        public boolean hasCloth() {
            return true;
        }

        /** Where the thing stands, in pixels. */
        public static double top(BlockState state) {
            return TOP[state.getValue(STYLE)];
        }

        /** A pillar, a case of glass, or a cushion. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            switch (state.getValue(STYLE)) {
                case 1 -> {
                    out.add(Lights.middle(8, 0, 8, 14, 2, FRAME));
                    out.add(Lights.middle(8, 2, 8, 12, 7, FRAME));
                    out.add(Lights.middle(8, 9, 8, 14, 2, FRAME));
                    for (double x : new double[] {1, 14.2}) {
                        for (double z : new double[] {1, 14.2}) {
                            out.add(new Box(x, 11, z, x + 0.8, 23, z + 0.8, IRON));
                        }
                    }
                    for (double at : new double[] {1.4, 14.6}) {
                        out.add(new Box(1.8, 11, at, 14.2, 23, at, GLASS));
                        out.add(new Box(at, 11, 1.8, at, 23, 14.2, GLASS));
                    }
                    out.add(Lights.middle(8, 23, 8, 14, 1, FRAME));
                }
                case 2 -> {
                    out.add(Lights.middle(8, 0, 8, 14, 1.5, FRAME));
                    out.add(Lights.middle(8, 1.5, 8, 12, 4, FRAME));
                    out.add(Lights.middle(8, 5.5, 8, 12, 2, CLOTH));
                    out.add(Lights.middle(8, 5.9, 8, 13, 1.2, CLOTH));
                }
                default -> {
                    out.add(Lights.middle(8, 0, 8, 12, 2, FRAME));
                    out.add(Lights.middle(8, 2, 8, 7, 7.5, FRAME));
                    out.add(Lights.middle(8, 9.5, 8, 10, 1, FRAME));
                    out.add(Lights.middle(8, 10.5, 8, 12, 1.5, FRAME));
                }
            }
            return out;
        }

        @Override
        public int which(BlockState state, BlockPos pos, Vec3 hit) {
            return 0;
        }
    }

    /** As much room as a chest. What it has most of lies on top for all to see. */
    public static class Barrel extends Furniture.Cabinet {
        public Barrel(Properties p) {
            super(p);
        }

        /** Open at the top, lying on its side, or with a wide rim and ropes. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            if (style == 1) { // its opening is at the front
                for (double x : new double[] {2, 11.5}) {
                    out.add(new Box(x, 0, 2, x + 2.5, 2.5, 14));
                }
                out.add(new Box(4, 1.5, 0.5, 12, 2.5, 15.5));
                out.add(new Box(4, 13.5, 0.5, 12, 14.5, 15.5));
                out.add(new Box(1.5, 4, 0.5, 2.5, 12, 15.5));
                out.add(new Box(13.5, 4, 0.5, 14.5, 12, 15.5));
                for (double x : new double[] {2.5, 12}) {
                    for (double y : new double[] {2.5, 12}) {
                        out.add(new Box(x, y, 0.5, x + 1.5, y + 1.5, 15.5));
                    }
                }
                out.add(new Box(2.5, 2.5, 14, 13.5, 13.5, 15));
                for (double z : new double[] {3, 11.5}) {
                    out.add(new Box(3.8, 1.2, z, 12.2, 1.5, z + 1.5, IRON));
                    out.add(new Box(3.8, 14.5, z, 12.2, 14.8, z + 1.5, IRON));
                    out.add(new Box(1.2, 3.8, z, 1.5, 12.2, z + 1.5, IRON));
                    out.add(new Box(14.5, 3.8, z, 14.8, 12.2, z + 1.5, IRON));
                }
                return out;
            }
            double high = style == 2 ? 12 : 15;
            out.add(new Box(4, 0, 1.5, 12, high, 2.5));
            out.add(new Box(4, 0, 13.5, 12, high, 14.5));
            out.add(new Box(1.5, 0, 4, 2.5, high, 12));
            out.add(new Box(13.5, 0, 4, 14.5, high, 12));
            for (double x : new double[] {2.5, 12}) {
                for (double z : new double[] {2.5, 12}) {
                    out.add(new Box(x, 0, z, x + 1.5, high, z + 1.5));
                }
            }
            out.add(new Box(2.5, 0, 2.5, 13.5, 1, 13.5));
            for (double y : style == 2 ? new double[] {9.5} : new double[] {2.5, 11.5}) {
                int tex = style == 2 ? WAX : IRON;
                out.add(new Box(3.8, y, 1.2, 12.2, y + 1.5, 1.5, tex));
                out.add(new Box(3.8, y, 14.5, 12.2, y + 1.5, 14.8, tex));
                out.add(new Box(1.2, y, 3.8, 1.5, y + 1.5, 12.2, tex));
                out.add(new Box(14.5, y, 3.8, 14.8, y + 1.5, 12.2, tex));
            }
            return out;
        }

        /** Where the heap starts when it is almost empty, and where it ends when it is full, in pixels from the bottom. */
        public static double[] heap(BlockState state) {
            return state.getValue(STYLE) == 2 ? new double[] {3, 11.5} : new double[] {3, 14.5};
        }
    }
}
