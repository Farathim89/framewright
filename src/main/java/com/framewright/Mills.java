package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** The sails of a windmill and the wheel of a watermill. Only the axle is a block; the rest turns freely around it. */
public final class Mills {
    private Mills() {
    }

    /** What both have in common: a size, a brake, and an axle that sticks out of a wall. */
    public abstract static class Turner extends Basic.Turned implements Moving {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
        public static final IntegerProperty SIZE = IntegerProperty.create("size", 0, 3);
        public static final BooleanProperty RUNNING = BooleanProperty.create("running");
        public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

        protected Turner(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(SIZE, 1).setValue(RUNNING, true).setValue(POWERED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, SIZE, RUNNING, POWERED);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new Moving.Entity(pos, state);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return STILL;
        }

        @Override
        public boolean clothWears() {
            return false;
        }

        /** From the middle to the end, in pixels. */
        public abstract double radius(BlockState state);

        @Override
        public double reach(BlockState state) {
            return Math.ceil(radius(state) / 16) + 0.5;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            BlockState state = face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face) : super.getStateForPlacement(context);
            return state.setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            super.neighborChanged(state, level, pos, block, from, moving);
            boolean powered = !level.isClientSide && level.hasNeighborSignal(pos);
            if (!level.isClientSide && powered != state.getValue(POWERED)) {
                level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
        }

        /** An empty hand sets it going or stops it, and while sneaking it makes it bigger. */
        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                BlockState next = player.isShiftKeyDown() ? state.cycle(SIZE) : state.cycle(RUNNING);
                level.setBlock(pos, next, Block.UPDATE_ALL);
                Cover.say(player, player.isShiftKeyDown() ? "size" + next.getValue(SIZE) : next.getValue(RUNNING) ? "mill_on" : "mill_off");
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        static boolean free(BlockState state) {
            return state.getValue(RUNNING) && !state.getValue(POWERED);
        }
    }

    public static class Sails extends Turner {
        private static final int[] LONG = {40, 56, 72, 96};

        public Sails(Properties p) {
            super(p);
        }

        @Override
        public double radius(BlockState state) {
            return LONG[state.getValue(SIZE)];
        }

        @Override
        public int copies(BlockState state) {
            return 4;
        }

        /** Big ones turn slower. Whole turns fit into a day, so that there is never a jump. */
        @Override
        public double speed(Level level, BlockPos pos, BlockState state) {
            return free(state) ? new double[] {2.25, 1.875, 1.5, 1.125}[state.getValue(SIZE)] : 0;
        }

        /** Cloth on a lattice, boards, or three-cornered cloth. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            switch (place & WHICH) {
                case HELD -> {
                    out.add(new Box(6.5, 6.5, 6, 9.5, 9.5, 11));
                    for (int i = 0; i < 4; i++) {
                        out.add(small(i, -0.6, 0, 0.6, 12, 7, 8, FRAME));
                        out.add(small(i, 0.6, 3.5, 5, 11.5, 7.4, 7.6, CLOTH));
                    }
                }
                case STILL -> {
                    out.add(new Box(6, 6, 5, 10, 10, 16));
                    out.add(new Box(4, 4, 14, 12, 12, 16));
                }
                case MIDDLE -> {
                    out.add(new Box(5, 5, 1, 11, 11, 5));
                    out.add(new Box(6.5, 6.5, -1, 9.5, 9.5, 1, IRON));
                }
                default -> {
                    double top = 8 + radius(state);
                    double wide = 9 + 12 + radius(state) / 16;
                    out.add(new Box(7.2, 8, 2.2, 8.8, top, 3.8));
                    if (style == 0) {
                        for (double y = 19; y < top - 1; y += 8) {
                            out.add(new Box(8.8, y, 2.5, wide, y + 1, 3.3));
                        }
                        out.add(new Box(wide - 1, 20, 2.6, wide, top - 1, 3.4));
                        out.add(new Box(8.8, 19.5, 3.5, wide - 0.5, top - 1.5, 3.5, CLOTH));
                    } else if (style == 1) {
                        for (double y = 19; y < top - 1; y += 7) {
                            out.add(new Box(8.8, y, 2.6, wide, Math.min(top - 1, y + 6), 3.4));
                        }
                    } else {
                        for (double y = 15; y < top - 1; y++) {
                            out.add(new Box(8.8, y, 3, 9.8 + (wide - 6) * (top - 1 - y) / (top - 16), y + 1, 3, CLOTH));
                        }
                        out.add(new Box(8.8, 14, 2.6, wide + 4, 15, 3.4));
                    }
                }
            }
            return out;
        }

        /** One of four small arms, a quarter turn from the last. Given by what is beside it and along it. */
        static Box small(int turn, double a0, double l0, double a1, double l1, double z0, double z1, int tex) {
            return switch (turn) {
                case 0 -> new Box(8 + a0, 8 + l0, z0, 8 + a1, 8 + l1, z1, tex);
                case 1 -> new Box(8 + l0, 8 - a1, z0, 8 + l1, 8 - a0, z1, tex);
                case 2 -> new Box(8 - a1, 8 - l1, z0, 8 - a0, 8 - l0, z1, tex);
                default -> new Box(8 - l1, 8 + a0, z0, 8 - l0, 8 + a1, z1, tex);
            };
        }
    }

    public static class Wheel extends Turner {
        public Wheel(Properties p) {
            super(p);
        }

        @Override
        public double radius(BlockState state) {
            return 23 + 16 * state.getValue(SIZE);
        }

        @Override
        public int copies(BlockState state) {
            return 8 + 4 * state.getValue(SIZE);
        }

        /** Water that flows or falls against the wheel decides which way it turns. Still water turns it too. */
        @Override
        public double speed(Level level, BlockPos pos, BlockState state) {
            if (!free(state)) {
                return 0;
            }
            Direction front = state.getValue(FACING);
            Direction side = front.getClockWise();
            int far = state.getValue(SIZE) + 1;
            boolean wet = false;
            double turn = 0;
            for (int a = -far; a <= far; a++) {
                for (int b = -far; b <= far; b++) {
                    if (Math.abs(Math.sqrt(a * a + b * b) - far) > 0.75) {
                        continue;
                    }
                    BlockPos at = pos.relative(side, a).above(b);
                    FluidState fluid = level.getFluidState(at);
                    if (!fluid.is(net.minecraft.tags.FluidTags.WATER)) {
                        continue;
                    }
                    wet = true;
                    Vec3 flow = fluid.getFlow(level, at);
                    Vec3 arm = new Vec3(side.getStepX() * a, b, side.getStepZ() * a);
                    turn += arm.cross(flow).dot(new Vec3(front.getStepX(), 0, front.getStepZ()));
                }
            }
            double fast = new double[] {3, 2.25, 1.5, 1.125}[state.getValue(SIZE)];
            return !wet ? 0 : turn < -0.05 ? -fast : fast;
        }

        /** With paddles, with closed buckets, or with iron rims. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            int rim = style == 2 ? IRON : FRAME;
            switch (place & WHICH) {
                case HELD -> {
                    out.add(new Box(6.5, 6.5, 4, 9.5, 9.5, 12, IRON));
                    for (int i = 0; i < 4; i++) {
                        for (double z : new double[] {4.5, 10.5}) {
                            out.add(Sails.small(i, -0.5, 1, 0.5, 6.5, z, z + 1, FRAME));
                            out.add(Sails.small(i, -3, 6, 3, 7.2, z, z + 1, FRAME));
                            out.add(Sails.small(i, 2.8, 4.5, 5.2, 6.2, z, z + 1, FRAME));
                        }
                        out.add(Sails.small(i, -0.5, 5, 0.5, 8, 5.5, 10.5, FRAME));
                        out.add(Sails.small(i, 4, 4, 5, 6, 5.5, 10.5, FRAME));
                    }
                }
                case STILL -> out.add(new Box(6.5, 6.5, 0, 9.5, 9.5, 16, IRON));
                case MIDDLE -> out.add(new Box(4, 4, 1, 12, 12, 15));
                default -> {
                    double end = radius(state);
                    double half = (end - 1) * Math.tan(Math.PI / copies(state));
                    for (double z : new double[] {1.5, 13}) {
                        out.add(new Box(7.2, 8, z + 0.2, 8.8, 8 + end - 3, z + 1.3));
                        out.add(new Box(8 - half, 8 + end - 4, z, 8 + half, 8 + end - 1, z + 1.5, rim));
                    }
                    out.add(new Box(7.3, 8 + end - 8, 3, 8.7, 8 + end, 13));
                    if (style == 1) {
                        out.add(new Box(8 - half, 8 + end - 7, 3, 8 + half, 8 + end - 6, 13));
                    }
                }
            }
            return out;
        }
    }
}
