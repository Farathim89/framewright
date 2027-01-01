package com.framewright;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** For the waterside: a landing for boats, a ladder down into the water and mooring posts. */
public final class Docks {
    private static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;

    private Docks() {
    }

    private static boolean wet(Level level, BlockPos pos) {
        return level.getFluidState(pos).getType() == Fluids.WATER;
    }

    /** A piece of a bridge that never has a railing, with fenders where it meets the water. Calls empty boats. */
    public static class Landing extends Bridge {
        private static final double CALL = 12;
        /** So far that boats at two sides do not touch. */
        private static final double BERTH = 1.4;
        private static final VoxelShape DECK = Block.box(0, 13, 0, 16, 16, 16);

        public Landing(Properties p) {
            super(p);
        }

        /** One bit for each side with fenders, then one for each side where the bridge goes on. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            int out = 0;
            Direction way = state.getValue(FACING);
            for (int i = 0; i < 4; i++) {
                BlockPos beside = pos.relative(way);
                if (bridge(level.getBlockState(beside))) {
                    out |= 16 << i;
                } else if (level.getBlockState(beside).getCollisionShape(level, beside).isEmpty()) {
                    out |= 1 << i;
                }
                way = way.getClockWise();
            }
            return out | posts(level, pos, state);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE) % 4;
            if (style == 2) {
                out.add(new Box(0, 12, 0, 16, 16, 16));
            } else {
                for (int x = 0; x < 16; x += 4) { // boards along the way, other than on the bridge
                    out.add(new Box(x + 0.2, 14, 0, x + 3.8, 16, 16));
                }
                out.add(new Box(0, 12, 2, 16, 14, 4));
                out.add(new Box(0, 12, 12, 16, 14, 14));
            }
            for (int side = 0; side < 4; side++) {
                if (rail(place, side)) {
                    out.add(turn(side, 0, 12.5, 0, 16, 15, 1, style == 3 ? IRON : FRAME));
                    for (double x : new double[] {3, 10}) { // rolls of rope
                        out.add(turn(side, x, 5, 0, x + 3, 11.5, 2.5, style == 3 ? DARK : WAX));
                        out.add(turn(side, x + 1, 11.5, 0.5, x + 2, 12.5, 1.5, IRON));
                    }
                }
                if ((place >> 8 + side & 1) == 1) {
                    out.add(turn(side, 6.5, 16, 0, 9.5, 32, 3, style == 3 ? IRON : FRAME));
                }
            }
            return out;
        }

        @Override
        public int inHand() {
            return 0b1111;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return DECK;
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return DECK;
        }

        /** Where a boat can lie beside it. */
        private static Vec3 berth(Level level, BlockPos pos, Direction way, Boat boat) {
            BlockPos beside = pos.relative(way);
            if (!level.getFluidState(beside).is(FluidTags.WATER) || bridge(level.getBlockState(beside))) {
                return null;
            }
            Vec3 at = new Vec3(pos.getX() + 0.5 + way.getStepX() * BERTH, pos.getY() + 0.55, pos.getZ() + 0.5 + way.getStepZ() * BERTH);
            AABB room = boat.getDimensions(boat.getPose()).makeBoundingBox(at);
            return level.noCollision(boat, room.deflate(0.02)) && level.getEntitiesOfClass(Boat.class, room, b -> b != boat).isEmpty() ? at : null;
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!player.getItemInHand(hand).isEmpty() || player.isPassenger()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                call(level, pos, player);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        private static void call(Level level, BlockPos pos, Player player) {
            Vec3 here = Vec3.atCenterOf(pos);
            List<Boat> boats = new ArrayList<>(level.getEntitiesOfClass(Boat.class, new AABB(pos).inflate(CALL), b -> b.getPassengers().isEmpty()));
            boats.sort(Comparator.comparingDouble(b -> b.distanceToSqr(here)));
            if (boats.isEmpty()) {
                Cover.say(player, "no_boat");
                return;
            }
            Direction look = player.getDirection();
            for (Direction way : new Direction[] {look, look.getClockWise(), look.getCounterClockWise(), look.getOpposite()}) {
                Vec3 at = berth(level, pos, way, boats.get(0));
                if (at != null) {
                    Boat boat = boats.get(0);
                    boat.setDeltaMovement(Vec3.ZERO);
                    boat.moveTo(at.x, at.y, at.z, way.getClockWise().toYRot(), 0); // lies along the landing
                    level.playSound(null, pos, SoundEvents.BOAT_PADDLE_WATER, SoundSource.BLOCKS, 1, 1);
                    return;
                }
            }
            Cover.say(player, "no_berth");
        }
    }

    /** Hangs at the edge of a bridge or the bank. Its front points away from there. */
    public static class DockLadder extends Basic.Turned implements SimpleWaterloggedBlock {
        /** Wood, rope, iron. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public DockLadder(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(WATERLOGGED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, WATERLOGGED);
        }

        private static boolean ladder(BlockState state) {
            return state.getBlock() instanceof DockLadder;
        }

        /** 1 if there is more of it above. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return ladder(level.getBlockState(pos.above())) ? 1 : 0;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            int side = style == 1 ? WAX : style == 2 ? IRON : FRAME;
            double wide = style == 0 ? 2 : 1.2;
            for (double x : new double[] {2, 14 - wide}) {
                out.add(new Box(x, 0, 13.5, x + wide, 16, 15.5, side));
                if (place == 0) { // to hold on to while one gets off
                    out.add(new Box(x, 16, 13.5, x + wide, 28, 15.5, side));
                    out.add(new Box(x, 26, 16, x + wide, 28, 20, side));
                    out.add(new Box(x, 16, 18, x + wide, 26, 20, side));
                }
            }
            for (int y = 2; y < 16; y += 4) {
                out.add(new Box(2 + wide, y, 14, 14 - wide, y + 1.2, 15.2, style == 2 ? IRON : FRAME));
            }
            return out;
        }

        private static VoxelShape solid(BlockState state) {
            return Shaped.join(List.of(new Box(1, 0, 13, 15, 16, 16)), state.getValue(FACING), false);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return solid(state);
        }

        @Override
        public FluidState getFluidState(BlockState state) {
            return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            if (state.getValue(WATERLOGGED)) {
                level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            }
            return super.updateShape(state, side, other, level, pos, otherPos);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.cycle(STYLE);
            for (Direction way : new Direction[] {Direction.UP, Direction.DOWN}) {
                for (BlockPos at = pos.relative(way); ladder(level.getBlockState(at)); at = at.relative(way)) {
                    level.setBlock(at, level.getBlockState(at).setValue(STYLE, next.getValue(STYLE)), Block.UPDATE_ALL);
                }
            }
            return next;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            BlockState state = defaultBlockState().setValue(FACING, face.getAxis().isHorizontal() ? face : context.getHorizontalDirection());
            BlockState above = context.getLevel().getBlockState(context.getClickedPos().above());
            if (ladder(above)) {
                state = state.setValue(FACING, above.getValue(FACING)).setValue(STYLE, above.getValue(STYLE));
            }
            return state.setValue(WATERLOGGED, wet(context.getLevel(), context.getClickedPos()));
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!level.isClientSide && placer instanceof Player player && ladder(level.getBlockState(pos.above()))) {
                Bridge.paint(this, state, level, pos, player, pos.above());
            }
        }

        /** Used on a bridge or a bank it hangs at the edge one looks at, and goes down until one can reach it from the water. */
        public static class Item extends Bridge.PartItem {
            private static final int DEEPEST = 24;
            private static final int UNDER_WATER = 2;

            public Item(Block block, Properties p) {
                super(block, p, 2);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                Direction look = context.getHorizontalDirection();
                BlockPos on = on(context);
                BlockState state = level.getBlockState(on);
                BlockPos first;
                if (context.replacingClickedOnBlock()) {
                    return super.place(context);
                } else if (ladder(state)) {
                    first = on;
                    while (ladder(level.getBlockState(first))) {
                        first = first.below();
                    }
                } else if (Bridge.bridge(state)) {
                    BlockPos end = Bridge.end(level, on, look);
                    first = end == null ? null : end.below();
                } else if (context.getClickedFace() == Direction.UP && level.getBlockState(on.relative(look)).canBeReplaced(context)) {
                    first = on.relative(look);
                } else {
                    return super.place(context);
                }
                if (first == null) {
                    return InteractionResult.FAIL;
                }
                InteractionResult done = put(context, first, look);
                int water = wet(level, first) ? 1 : 0;
                for (int i = 1; i < DEEPEST && water < UNDER_WATER && done.consumesAction() && !context.isSecondaryUseActive() && !context.getItemInHand().isEmpty(); i++) {
                    BlockPos at = first.below(i);
                    if (!put(context, at, look).consumesAction()) {
                        break;
                    }
                    water += wet(level, at) ? 1 : 0;
                }
                return done;
            }
        }
    }

    /** A post in the middle of a block or at one of its edges. Several on top of each other make a pile that stands in the water. */
    public static class MooringPost extends Basic implements SimpleWaterloggedBlock {
        /** Pile with a rope, iron bollard, stone bollard, cleat. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);
        /** 0 is the middle, then north, east, south and west. */
        public static final IntegerProperty EDGE = IntegerProperty.create("edge", 0, 4);

        public MooringPost(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(EDGE, 0).setValue(WATERLOGGED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, EDGE, WATERLOGGED);
        }

        private static Direction edge(BlockState state) {
            int edge = state.getValue(EDGE);
            return edge == 0 ? null : Direction.from2DDataValue(edge + 1);
        }

        private static int number(Direction way) {
            return way == null ? 0 : (way.get2DDataValue() + 2) % 4 + 1;
        }

        /** 1 if the pile goes on above. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return level.getBlockState(pos.above()).is(this) ? 1 : 0;
        }

        private static Box middle(double x, double z, double wide, double y0, double y1, int tex) {
            return new Box(x - wide / 2, y0, z - wide / 2, x + wide / 2, y1, z + wide / 2, tex);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            Direction edge = edge(state);
            double x = 8 + (edge == null ? 0 : edge.getStepX() * 5);
            double z = 8 + (edge == null ? 0 : edge.getStepZ() * 5);
            if (place == 1) {
                out.add(middle(x, z, 4, 0, 16, FRAME));
                return out;
            }
            switch (state.getValue(STYLE)) {
                case 0 -> {
                    out.add(middle(x, z, 4, 0, 14, FRAME));
                    out.add(middle(x, z, 5, 14, 15, FRAME));
                    for (double y : new double[] {6, 7.6, 9.2}) {
                        out.add(middle(x, z, 5, y, y + 1.2, WAX));
                    }
                }
                case 1 -> {
                    out.add(middle(x, z, 6, 0, 1, IRON));
                    out.add(middle(x, z, 3.5, 1, 7, IRON));
                    out.add(middle(x, z, 5.5, 7, 9, IRON));
                    out.add(new Box(x - 3, 4, z - 0.7, x + 3, 5.4, z + 0.7, IRON));
                }
                case 2 -> {
                    out.add(middle(x, z, 6, 0, 3, FRAME));
                    out.add(middle(x, z, 5, 3, 9, FRAME));
                    out.add(middle(x, z, 6, 9, 11, FRAME));
                    out.add(middle(x, z, 5.6, 5, 6.4, WAX));
                }
                default -> {
                    boolean along = edge != null && edge.getAxis() == Direction.Axis.X; // lies along the edge
                    out.add(along ? new Box(x - 1.5, 0, z - 3, x + 1.5, 1, z + 3, IRON) : new Box(x - 3, 0, z - 1.5, x + 3, 1, z + 1.5, IRON));
                    out.add(along ? new Box(x - 0.8, 1, z - 1.8, x + 0.8, 3.5, z + 1.8, IRON) : new Box(x - 1.8, 1, z - 0.8, x + 1.8, 3.5, z + 0.8, IRON));
                    out.add(along ? new Box(x - 0.9, 3.5, z - 5, x + 0.9, 5, z + 5, IRON) : new Box(x - 5, 3.5, z - 0.9, x + 5, 5, z + 0.9, IRON));
                }
            }
            return out;
        }

        @Override
        public FluidState getFluidState(BlockState state) {
            return state.getValue(WATERLOGGED) ? Fluids.WATER.getSource(false) : super.getFluidState(state);
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            if (state.getValue(WATERLOGGED)) {
                level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
            }
            return super.updateShape(state, side, other, level, pos, otherPos);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState below = context.getLevel().getBlockState(context.getClickedPos().below());
            BlockState state = defaultBlockState().setValue(WATERLOGGED, wet(context.getLevel(), context.getClickedPos()));
            if (below.is(this)) {
                return state.setValue(EDGE, below.getValue(EDGE)).setValue(STYLE, below.getValue(STYLE));
            }
            Vec3 hit = context.getClickLocation();
            double x = hit.x - context.getClickedPos().getX() - 0.5;
            double z = hit.z - context.getClickedPos().getZ() - 0.5;
            return Math.max(Math.abs(x), Math.abs(z)) < 0.2 ? state : state.setValue(EDGE, number(Direction.getNearest(x, 0, z)));
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!level.isClientSide && placer instanceof Player player && level.getBlockState(pos.below()).is(this)) {
                Bridge.paint(this, state, level, pos, player, pos.below());
            }
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return edge(state) == null ? state : state.setValue(EDGE, number(rotation.rotate(edge(state))));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return edge(state) == null ? state : state.setValue(EDGE, number(mirror.mirror(edge(state))));
        }
    }
}
