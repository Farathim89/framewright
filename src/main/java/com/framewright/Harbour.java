package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;

/** What stands around in a harbour: crates, nets and buoys. */
public final class Harbour {
    private Harbour() {
    }

    /** As much room as a chest, and others can stand on it. */
    public static class Crate extends Furniture.Cabinet {
        public Crate(Properties p) {
            super(p);
        }

        /** Closed, open with straw in it, or with iron corners and ropes to carry it. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            double top = style == 1 ? 11 : 15;
            out.add(new Box(1, 1, 1, 15, top, 15, style == 1 ? WAX : FRAME));
            for (double y = 0; y < 15; y += 5.5) { // boards all around
                out.add(new Box(0.5, y, 0.5, 15.5, y + 4.5, 1.5));
                out.add(new Box(0.5, y, 14.5, 15.5, y + 4.5, 15.5));
                out.add(new Box(0.5, y, 1.5, 1.5, y + 4.5, 14.5));
                out.add(new Box(14.5, y, 1.5, 15.5, y + 4.5, 14.5));
            }
            for (double x : new double[] {0, 13.5}) {
                for (double z : new double[] {0, 13.5}) {
                    out.add(new Box(x, 0, z, x + 2.5, 16, z + 2.5, style == 2 ? IRON : FRAME));
                }
            }
            if (style != 1) {
                for (double z = 1; z < 15; z += 5) {
                    out.add(new Box(0.5, 15, z, 15.5, 16, z + 4));
                }
            }
            if (style == 2) {
                for (double x : new double[] {-0.8, 15.5}) {
                    out.add(new Box(x, 7, 5, x + 1.3, 8, 11, WAX));
                    out.add(new Box(x, 8, 5, x + 1.3, 10, 6, WAX));
                    out.add(new Box(x, 8, 10, x + 1.3, 10, 11, WAX));
                }
            }
            return out;
        }
    }

    /** Hangs on a wall, or between posts of its own. Neighbours go on as one net. */
    public static class Net extends Basic.Turned {
        public static final BooleanProperty STAND = BooleanProperty.create("stand");
        /** With floats, hanging in folds, or only the net. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
        private static final int LEFT = 1;
        private static final int RIGHT = 2;
        private static final int UP = 4;
        private static final int DOWN = 8;

        public Net(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STAND, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STAND, STYLE);
        }

        private boolean same(BlockGetter level, BlockPos pos, BlockState state) {
            BlockState other = level.getBlockState(pos);
            return other.is(this) && other.getValue(FACING) == state.getValue(FACING) && other.getValue(STAND).equals(state.getValue(STAND));
        }

        /** With the front to the north, the low end of x is to the west. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            Direction front = state.getValue(FACING);
            return (same(level, pos.relative(front.getCounterClockWise()), state) ? LEFT : 0) | (same(level, pos.relative(front.getClockWise()), state) ? RIGHT : 0)
                | (same(level, pos.above(), state) ? UP : 0) | (same(level, pos.below(), state) ? DOWN : 0);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            boolean stand = state.getValue(STAND);
            int style = state.getValue(STYLE);
            double z = stand ? 8 : 14.5;
            if (style == 1) { // in folds
                for (int i = 0; i < 4; i++) {
                    double deep = z - (i % 2 == 0 ? 0 : 1.5);
                    out.add(new Box(i * 4, 0, deep, i * 4 + 4, 16, deep, NET));
                }
            } else {
                out.add(new Box(0, 0, z, 16, 16, z, NET));
            }
            if ((place & UP) == 0) {
                out.add(new Box(0, 14.5, z - 0.5, 16, 15.5, z + 0.5, stand ? FRAME : WAX));
                if (style == 0) {
                    for (double x = 1.5; x < 16; x += 5) {
                        out.add(new Box(x, 13.8, z - 1.3, x + 3, 16, z + 1.3));
                    }
                }
            }
            if ((place & DOWN) == 0 && style == 0) {
                for (double x = 1; x < 16; x += 4) {
                    out.add(new Box(x, 0, z - 0.6, x + 1.5, 1.2, z + 0.6, IRON));
                }
            }
            if (stand && (place & LEFT) == 0) {
                out.add(new Box(0, 0, 7, 2, 16, 9));
            }
            if (stand && (place & RIGHT) == 0) {
                out.add(new Box(14, 0, 7, 16, 16, 9));
            }
            return out;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Level level = context.getLevel();
            BlockPos pos = context.getClickedPos();
            BlockState on = level.getBlockState(pos.relative(context.getClickedFace().getOpposite()));
            if (on.is(this)) {
                return on.setValue(Cover.GLOW, false);
            }
            Direction face = context.getClickedFace();
            return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face)
                : defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite()).setValue(STAND, true);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        /** Used on the front of a net it goes on beside it, or above or below it, at the edge that was clicked. */
        public static class Item extends Bridge.PartItem {
            public Item(Block block, Properties p) {
                super(block, p, 3);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                BlockPos on = on(context);
                BlockState state = level.getBlockState(on);
                if (context.isSecondaryUseActive() || context.replacingClickedOnBlock() || !(state.getBlock() instanceof Net)
                        || context.getClickedFace().getAxis() != state.getValue(FACING).getAxis()) {
                    return super.place(context);
                }
                Direction side = state.getValue(FACING).getClockWise();
                double x = (context.getClickLocation().x - on.getX() - 0.5) * side.getStepX() + (context.getClickLocation().z - on.getZ() - 0.5) * side.getStepZ();
                double y = context.getClickLocation().y - on.getY() - 0.5;
                Direction way = Math.abs(x) > Math.abs(y) ? x > 0 ? side : side.getOpposite() : y > 0 ? Direction.UP : Direction.DOWN;
                return put(context, on.relative(way), way);
            }
        }
    }

    /** A lamp that lies on the water. It is in the block above, and its body reaches down into the water. */
    public static class Buoy extends Lights.Lamp {
        /** A cone with a cage, a barrel with a lantern, or a tall mark for the way in. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Buoy(Properties p) {
            super(p, Lights.Mode.NIGHT);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int glass = Lights.glass(state);
            switch (state.getValue(STYLE)) {
                case 1 -> {
                    out.add(new Box(1, -6, 4, 15, 2, 12)); // a barrel that lies on its side
                    out.add(new Box(1.01, -5, 3, 14.99, 1, 13));
                    for (double x : new double[] {3, 11.5}) {
                        out.add(new Box(x, -6.3, 3.7, x + 1.5, 2.3, 12.3, IRON));
                    }
                    out.add(Lights.middle(8, 2, 8, 2, 3, IRON));
                    Lights.cage(out, 5, 8, 6, 8, glass);
                }
                case 2 -> {
                    out.add(Lights.middle(8, -6, 8, 10, 7, Shaped.FRAME));
                    out.add(Lights.middle(8, 1, 8, 4, 7, Shaped.FRAME));
                    for (int side = 0; side < 4; side++) {
                        double x = side < 2 ? 4 : 11;
                        double z = side % 2 == 0 ? 4 : 11;
                        out.add(new Box(x, 1, z, x + 1, 9, z + 1, IRON));
                    }
                    out.add(Lights.middle(8, 8, 8, 9, 1, IRON));
                    out.add(Lights.middle(8, 9, 8, 4, 5, glass));
                    out.add(Lights.middle(8, 14, 8, 6, 1, Shaped.FRAME));
                }
                default -> {
                    out.add(Lights.middle(8, -6, 8, 12, 7, Shaped.FRAME));
                    out.add(Lights.middle(8, 1, 8, 9, 3, Shaped.FRAME));
                    out.add(Lights.middle(8, 4, 8, 6, 3, Shaped.FRAME));
                    out.add(Lights.middle(8, 1.2, 8, 9.6, 1, WAX));
                    Lights.cage(out, 7, 8, 5, 7, glass);
                }
            }
            return out;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Level level = context.getLevel();
            return defaultBlockState().setValue(Lights.LIT, !level.isDay());
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        /** Used on water it lies on the water. */
        public static class Item extends Lights.Item {
            public Item(Block block, Properties p) {
                super(block, p);
            }

            private static BlockHitResult above(Level level, Player player) {
                BlockHitResult hit = Bridge.Item.water(level, player);
                return hit == null || !level.getBlockState(hit.getBlockPos().above()).canBeReplaced() || !level.getFluidState(hit.getBlockPos().above()).isEmpty()
                    ? null : new BlockHitResult(hit.getLocation(), Direction.UP, hit.getBlockPos().above(), false);
            }

            @Override
            public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
                BlockHitResult hit = above(level, player);
                return hit == null ? super.use(level, player, hand)
                    : new InteractionResultHolder<>(super.useOn(new UseOnContext(player, hand, hit)), player.getItemInHand(hand));
            }

            @Override
            public InteractionResult useOn(UseOnContext context) {
                BlockHitResult hit = above(context.getLevel(), context.getPlayer());
                return super.useOn(hit == null ? context : new UseOnContext(context.getPlayer(), context.getHand(), hit));
            }
        }
    }
}
