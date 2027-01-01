package com.framewright;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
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
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Doors, gates and windows of any size: pieces that touch each other in one plane act and look as one. */
public final class Panels {
    /** Leaves longer than this are not drawn further out, because chunks can only be drawn so far outside themselves. */
    private static final int REACH = 8;

    private Panels() {
    }

    public abstract static class Panel extends Basic.Turned {
        public static final BooleanProperty OPEN = BlockStateProperties.OPEN;
        public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
        public static final BooleanProperty THICK = BooleanProperty.create("thick");
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 5);
        private static final int LIMIT = 4096;
        private static final int SPAN = 63;

        Panel(Properties p) {
            super(p.dynamicShape());
            registerDefaultState(defaultBlockState().setValue(OPEN, false).setValue(POWERED, false).setValue(THICK, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(OPEN, POWERED, THICK, STYLE);
        }

        /** How many looks the hammer goes through. */
        abstract int styles();

        abstract SoundEvent sound(boolean open);

        /** Front and back of the closed panel, in pixels. */
        abstract double[] depth(BlockState state);

        /** What blocks the way and can be clicked while it is open. */
        abstract List<Box> openParts(BlockState state, int place);

        /** Whether the leaves go to the back, away from whoever opens it. Only matters for swinging ones. */
        boolean swings() {
            return false;
        }

        boolean redstone() {
            return true;
        }

        static double thick(BlockState state, double thin, double thick) {
            return state.getValue(THICK) ? thick : thin;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            int style = (state.getValue(STYLE) + 1) % styles();
            boolean thick = state.getValue(THICK) != (style == 0);
            for (BlockPos part : parts(level, pos, state)) {
                level.setBlock(part, level.getBlockState(part).setValue(STYLE, style).setValue(THICK, thick), Block.UPDATE_ALL);
            }
            return level.getBlockState(pos);
        }

        boolean same(BlockState state, BlockState other) {
            return other.is(this) && other.getValue(FACING) == state.getValue(FACING);
        }

        /** Every piece of this door, found by walking along the panel. */
        Set<BlockPos> parts(Level level, BlockPos start, BlockState state) {
            Direction side = state.getValue(FACING).getClockWise();
            Direction[] ways = {Direction.UP, Direction.DOWN, side, side.getOpposite()};
            Set<BlockPos> found = new LinkedHashSet<>();
            ArrayDeque<BlockPos> todo = new ArrayDeque<>();
            todo.add(start);
            found.add(start);
            while (!todo.isEmpty() && found.size() < LIMIT) {
                BlockPos at = todo.poll();
                for (Direction way : ways) {
                    BlockPos next = at.relative(way);
                    if (!found.contains(next) && level.isLoaded(next) && same(state, level.getBlockState(next))) {
                        found.add(next);
                        todo.add(next);
                    }
                }
            }
            return found;
        }

        private static int along(BlockPos pos, Direction side) {
            return pos.getX() * side.getStepX() + pos.getZ() * side.getStepZ();
        }

        /** Tells every piece where it sits. */
        void arrange(Level level, BlockPos pos, BlockState state, Boolean away) {
            Direction side = state.getValue(FACING).getClockWise();
            Set<BlockPos> parts = parts(level, pos, state);
            int low = Integer.MAX_VALUE, high = Integer.MIN_VALUE, bottom = Integer.MAX_VALUE, top = Integer.MIN_VALUE;
            for (BlockPos part : parts) {
                low = Math.min(low, along(part, side));
                high = Math.max(high, along(part, side));
                bottom = Math.min(bottom, part.getY());
                top = Math.max(top, part.getY());
            }
            CoverEntity first = Cover.at(level, pos);
            boolean back = away != null ? away : first != null && Shaped.away(first.look().place());
            for (BlockPos part : parts) {
                CoverEntity entity = Cover.at(level, part);
                if (entity != null) {
                    int at = along(part, side);
                    entity.setPlace(Shaped.place(Math.min(SPAN, at - low), Math.min(SPAN, high - at), Math.min(SPAN, top - part.getY()), Math.min(SPAN, part.getY() - bottom), back));
                }
            }
        }

        private void set(Level level, BlockPos pos, BlockState state, boolean open, boolean powered, Boolean away) {
            if (open && swings()) {
                arrange(level, pos, state, away == null || away);
            }
            // only tells clients: telling neighbours here would make the pieces answer each other
            for (BlockPos part : parts(level, pos, state)) {
                level.setBlock(part, level.getBlockState(part).setValue(OPEN, open).setValue(POWERED, powered), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            if (open != state.getValue(OPEN)) {
                level.playSound(null, pos, sound(open), SoundSource.BLOCKS, 0.6F, 0.7F);
                level.gameEvent(null, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
            }
        }

        /** For a winch: with nothing to say about redstone. */
        void open(Level level, BlockPos pos, BlockState state, boolean open) {
            if (open != state.getValue(OPEN)) {
                set(level, pos, state, open, state.getValue(POWERED), null);
            }
        }

        InteractionResult toggle(BlockState state, Level level, BlockPos pos, Player player) {
            if (!level.isClientSide) {
                Vec3 from = player.position().subtract(Vec3.atCenterOf(pos));
                Direction front = state.getValue(FACING);
                set(level, pos, state, !state.getValue(OPEN), state.getValue(POWERED), from.x * front.getStepX() + from.z * front.getStepZ() >= 0);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            // another piece in the hand makes the door bigger
            return player.getItemInHand(hand).is(asItem()) ? InteractionResult.PASS : toggle(state, level, pos, player);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            if (redstone() && !level.isClientSide && !level.getBlockState(from).is(this)) {
                boolean powered = false;
                for (BlockPos part : parts(level, pos, state)) {
                    powered |= level.hasNeighborSignal(part);
                }
                if (powered != state.getValue(POWERED)) {
                    set(level, pos, state, powered, powered, null);
                }
            }
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(state, level, pos, old, moving);
            if (!old.is(this) && !level.isClientSide) {
                arrange(level, pos, state, null);
            }
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(state, level, pos, next, moving);
            if (!next.is(this) && !level.isClientSide) {
                Direction side = state.getValue(FACING).getClockWise();
                for (Direction way : new Direction[] {Direction.UP, Direction.DOWN, side, side.getOpposite()}) {
                    BlockPos near = pos.relative(way);
                    if (level.isLoaded(near) && same(state, level.getBlockState(near))) {
                        arrange(level, near, level.getBlockState(near), null);
                    }
                }
            }
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockPos pos = context.getClickedPos();
            Direction front = context.getHorizontalDirection().getOpposite();
            // a new piece joins the door it touches, also when it is put on from the back
            for (Direction facing : new Direction[] {front, front.getOpposite(), front.getClockWise(), front.getCounterClockWise()}) {
                BlockState state = defaultBlockState().setValue(FACING, facing);
                Direction side = facing.getClockWise();
                for (BlockPos near : new BlockPos[] {pos.above(), pos.below(), pos.relative(side), pos.relative(side.getOpposite())}) {
                    BlockState other = context.getLevel().getBlockState(near);
                    if (same(state, other)) {
                        return other.setValue(Cover.GLOW, false);
                    }
                }
            }
            return defaultBlockState().setValue(FACING, front);
        }

        static int place(BlockGetter level, BlockPos pos) {
            CoverEntity entity = Cover.at(level, pos);
            return entity == null ? 0 : entity.look().place();
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return collision(state, place(level, pos));
        }

        public VoxelShape collision(BlockState state, int place) {
            if (MADE.size() > 30000) {
                MADE.clear();
            }
            return MADE.computeIfAbsent(new Key(state, place), k -> {
                double[] z = depth(state);
                return Shaped.join(state.getValue(OPEN) ? openParts(state, place) : List.of(new Box(0, 0, z[0], 16, 16, z[1])), front(state), false);
            });
        }

        @Override
        public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
            return state.getValue(OPEN);
        }

        // ---- two leaves that part in the middle

        static int wide(int place) {
            return Shaped.left(place) + Shaped.right(place) + 1;
        }

        static boolean leftLeaf(int place) {
            return Shaped.left(place) < (wide(place) + 1) / 2;
        }

        static int leaf(int place) {
            return leftLeaf(place) ? (wide(place) + 1) / 2 : wide(place) / 2;
        }

        /** Pieces between this one and the post its leaf hangs on. */
        static int reach(int place) {
            return leftLeaf(place) ? Shaped.left(place) : Shaped.right(place);
        }

        /** Strips along the outer edge of each leaf: the post end, the meeting end, the top and the bottom. */
        static void rim(List<Box> out, int place, double wide, double z0, double z1) {
            boolean post = reach(place) == 0;
            boolean meet = reach(place) == leaf(place) - 1;
            if (leftLeaf(place) ? post : meet) {
                out.add(new Box(0, 0, z0, wide, 16, z1));
            }
            if (leftLeaf(place) ? meet : post) {
                out.add(new Box(16 - wide, 0, z0, 16, 16, z1));
            }
            if (Shaped.up(place) == 0) {
                out.add(new Box(0, 16 - wide, z0, 16, 16, z1));
            }
            if (Shaped.down(place) == 0) {
                out.add(new Box(0, 0, z0, 16, wide, z1));
            }
        }

        /** A ring by the edge where the leaves meet, one block up when there is room. */
        static void handle(List<Box> out, int place, double z0, double z1) {
            int high = Shaped.up(place) + Shaped.down(place) + 1;
            if (reach(place) == leaf(place) - 1 && Shaped.down(place) == Math.min(1, high - 1)) {
                double x = leftLeaf(place) ? 12.5 : 1.5;
                out.add(new Box(x, 5, z0, x + 2, 9, z1, IRON));
            }
        }

        /** Turns a leaf a quarter around its post. */
        static Vec3 swing(Vec3 p, int place, double z0, double z1) {
            boolean left = leftLeaf(place);
            double x = (left ? p.x : 16 - p.x) + reach(place) * 16;
            double across = Shaped.away(place) ? z1 - p.z : p.z - z0;
            double out = Shaped.away(place) ? z0 + x : z1 - x;
            double here = across - reach(place) * 16;
            return new Vec3(left ? here : 16 - here, p.y, out);
        }
    }

    /** Rolls up. What stays is the roll at the top and the rails at the sides. */
    public static class Garage extends Panel {
        public Garage(Properties p) {
            super(p);
        }

        @Override
        int styles() {
            return 6;
        }

        @Override
        SoundEvent sound(boolean open) {
            return open ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT;
        }

        @Override
        double[] depth(BlockState state) {
            return new double[] {16 - thick(state, 2, 4), 16};
        }

        @Override
        List<Box> openParts(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            double z = depth(state)[0];
            if (Shaped.up(place) == 0) {
                double roll = thick(state, 4, 6);
                out.add(new Box(0, 16 - roll, 16 - roll, 16, 16, 16));
            }
            if (Shaped.left(place) == 0) {
                out.add(new Box(0, 0, z, 1, 16, 16));
            }
            if (Shaped.right(place) == 0) {
                out.add(new Box(15, 0, z, 16, 16, 16));
            }
            return out;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            if (state.getValue(OPEN)) {
                return openParts(state, place);
            }
            List<Box> out = new ArrayList<>();
            double a = depth(state)[0];
            double b = 16;
            double in = (b - a) * 0.3;
            int style = state.getValue(STYLE);
            if (style == 2 || style == 0 && Shaped.up(place) == 0) {
                out.add(new Box(0, 0, a, 16, 2, b));
                out.add(new Box(0, 14, a, 16, 16, b));
                out.add(new Box(0, 2, a, 2, 14, b));
                out.add(new Box(14, 2, a, 16, 14, b));
                out.add(new Box(0, 0, (a + b) / 2, 16, 16, (a + b) / 2, GLASS));
                return out;
            }
            switch (style) {
                case 3 -> {
                    for (int y = 0; y < 16; y += 4) {
                        double by = y % 8 == 0 ? in : 0;
                        out.add(new Box(0, y, a + by, 16, y + 4, b - by));
                    }
                }
                case 4 -> {
                    out.add(new Box(0, 0, a + in, 16, 16, b - in));
                    for (int x = 1; x < 16; x += 8) {
                        for (int y = 1; y < 16; y += 8) {
                            out.add(new Box(x, y, a, x + 6, y + 6, b));
                        }
                    }
                }
                case 5 -> {
                    for (int x = 0; x < 16; x += 4) {
                        double by = x % 8 == 0 ? in : 0;
                        out.add(new Box(x, 0, a + by, x + 4, 16, b - by));
                    }
                    rim(out, Shaped.place(Shaped.left(place), 0, Shaped.up(place), Shaped.down(place), false), 2, a, b);
                }
                default -> {
                    out.add(new Box(0, 0, a + in, 16, 16, b - in));
                    // wide boards that run on over the whole door, with a gap at its edges
                    double x0 = Shaped.left(place) == 0 ? 1.5 : 0;
                    double x1 = Shaped.right(place) == 0 ? 14.5 : 16;
                    out.add(new Box(x0, 1, a, x1, 7, b));
                    out.add(new Box(x0, 9, a, x1, 15, b));
                }
            }
            return out;
        }
    }

    /** Two big wings that swing open from the middle. */
    public static class CastleGate extends Panel {
        public CastleGate(Properties p) {
            super(p);
        }

        @Override
        int styles() {
            return 4;
        }

        @Override
        boolean swings() {
            return true;
        }

        @Override
        SoundEvent sound(boolean open) {
            return open ? SoundEvents.FENCE_GATE_OPEN : SoundEvents.FENCE_GATE_CLOSE;
        }

        @Override
        double[] depth(BlockState state) {
            double half = thick(state, 2, 3);
            return new double[] {8 - half, 8 + half};
        }

        @Override
        List<Box> openParts(BlockState state, int place) {
            double[] z = depth(state);
            double wide = z[1] - z[0];
            if (reach(place) != 0) {
                return List.of();
            }
            double x = leftLeaf(place) ? 0 : 16 - wide;
            return List.of(Shaped.away(place) ? new Box(x, 0, z[0], x + wide, 16, 16) : new Box(x, 0, 0, x + wide, 16, z[1]));
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            if (state.getValue(OPEN) && reach(place) >= REACH) {
                return List.of();
            }
            List<Box> out = new ArrayList<>();
            double[] z = depth(state);
            int style = state.getValue(STYLE);
            for (int x = 0; x < 16; x += 4) { // upright planks
                double in = x % 8 == 0 ? 1.2 : 0.9;
                out.add(new Box(x, 0, z[0] + in, x + 4, 16, z[1] - in));
            }
            if (style != 3) {
                rim(out, place, 3, z[0], z[1]);
            }
            if (style == 0) { // iron bands
                out.add(new Box(0, 7, z[0] + 0.4, 16, 9, z[1] - 0.4, IRON));
            } else if (style == 1) { // beams
                out.add(new Box(0, 6, z[0], 16, 10, z[1]));
                out.add(new Box(6, 0, z[0] + 0.2, 10, 16, z[1] - 0.2));
            } else if (style == 2) { // studs
                for (int i = 0; i < 4; i++) {
                    double x = i % 2 == 0 ? 3.5 : 11.5;
                    double y = i < 2 ? 3.5 : 11.5;
                    out.add(new Box(x, y, z[0], x + 1, y + 1, z[1], IRON));
                }
            }
            handle(out, place, z[0] - 0.7, z[1] + 0.7);
            return out;
        }

        @Override
        public Vec3 moved(BlockState state, int place, Vec3 point) {
            double[] z = depth(state);
            return state.getValue(OPEN) ? swing(point, place, z[0], z[1]) : null;
        }
    }

    /** A grate that lifts into the wall above. */
    public static class Portcullis extends Panel {
        public Portcullis(Properties p) {
            super(p);
        }

        @Override
        int styles() {
            return 3;
        }

        @Override
        SoundEvent sound(boolean open) {
            return SoundEvents.CHAIN_PLACE;
        }

        @Override
        double[] depth(BlockState state) {
            double half = thick(state, 1.5, 2.5);
            return new double[] {8 - half, 8 + half};
        }

        @Override
        List<Box> openParts(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            double[] z = depth(state);
            rails(out, place, z);
            if (Shaped.up(place) == 0) {
                out.add(new Box(0, 10, z[0], 16, 16, z[1]));
            }
            return out;
        }

        private static void rails(List<Box> out, int place, double[] z) {
            if (Shaped.left(place) == 0) {
                out.add(new Box(0, 0, z[0] - 1, 1, 16, z[1] + 1, FRAME, true));
            }
            if (Shaped.right(place) == 0) {
                out.add(new Box(15, 0, z[0] - 1, 16, 16, z[1] + 1, FRAME, true));
            }
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            double[] z = depth(state);
            boolean open = state.getValue(OPEN);
            rails(out, place, z);
            if (open && Shaped.up(place) > 0) {
                return out;
            }
            double low = open ? 10 : 0;
            boolean tips = open || Shaped.down(place) == 0;
            int step = state.getValue(STYLE) == 1 ? 4 : 8;
            double bar = state.getValue(STYLE) == 1 ? 1.5 : 3;
            for (double x = step / 2.0; x < 16; x += step) {
                out.add(new Box(x - bar / 2, tips ? low + 2 : low, z[0], x + bar / 2, 16, z[1]));
                if (tips) { // pointed ends
                    out.add(new Box(x - bar / 4, low, z[0] + 0.7, x + bar / 4, low + 2, z[1] - 0.7));
                }
            }
            for (double y = 3; y < 16; y += 8) {
                if (y >= low) {
                    out.add(new Box(0, y, z[0] + 0.5, 16, y + 2, z[1] - 0.5));
                }
            }
            if (state.getValue(STYLE) == 2) { // closed with a plate behind the bars
                out.add(new Box(0, low + 3, 7.5, 16, 16, 8.5));
            }
            return out;
        }
    }

    /** Two leaves that slide to the sides in front of the wall, like the doors of a barn. */
    public static class SlidingGate extends Panel {
        public SlidingGate(Properties p) {
            super(p);
        }

        @Override
        int styles() {
            return 4;
        }

        @Override
        SoundEvent sound(boolean open) {
            return open ? SoundEvents.BARREL_OPEN : SoundEvents.BARREL_CLOSE;
        }

        @Override
        double[] depth(BlockState state) {
            return new double[] {0, thick(state, 2, 4)};
        }

        @Override
        List<Box> openParts(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            double z = depth(state)[1];
            if (Shaped.left(place) == 0) {
                out.add(new Box(0, 0, 0, 2, 16, z, FRAME, true));
            }
            if (Shaped.right(place) == 0) {
                out.add(new Box(14, 0, 0, 16, 16, z, FRAME, true));
            }
            return out;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            boolean open = state.getValue(OPEN);
            List<Box> out = new ArrayList<>(open ? openParts(state, place) : List.of());
            if (open && leaf(place) > REACH) {
                return out;
            }
            double b = depth(state)[1];
            int style = state.getValue(STYLE);
            double in = b * 0.25;
            if (style == 2) {
                out.add(new Box(0, 0, b / 2, 16, 16, b / 2, GLASS));
            } else {
                for (int i = 0; i < 16; i += 4) {
                    double by = i % 8 == 0 ? in * 1.3 : in;
                    out.add(style == 3 ? new Box(0, i, by, 16, i + 4, b - by) : new Box(i, 0, by, i + 4, 16, b - by));
                }
            }
            rim(out, place, 3, 0, b);
            if (style == 1) {
                out.add(new Box(0, 6.5, 0.1, 16, 9.5, b - 0.1));
            }
            handle(out, place, -0.7, b + 0.7);
            return out;
        }

        @Override
        public Vec3 moved(BlockState state, int place, Vec3 point) {
            if (!state.getValue(OPEN)) {
                return null;
            }
            double by = leaf(place) * 16 - 2;
            return new Vec3(point.x + (leftLeaf(place) ? -by : by), point.y, point.z - depth(state)[1] - 0.05);
        }
    }

    /** Glass in a frame. Opens by an empty hand only, so that blocks can be put against it. */
    public static class Window extends Panel {
        public Window(Properties p) {
            super(p);
        }

        @Override
        int styles() {
            return 6;
        }

        @Override
        boolean swings() {
            return true;
        }

        @Override
        boolean redstone() {
            return false;
        }

        @Override
        SoundEvent sound(boolean open) {
            return open ? SoundEvents.WOODEN_TRAPDOOR_OPEN : SoundEvents.WOODEN_TRAPDOOR_CLOSE;
        }

        @Override
        double[] depth(BlockState state) {
            double half = thick(state, 1.5, 3);
            return new double[] {8 - half, 8 + half};
        }

        /** The first glass goes into the window, before it can become the look of its frame. */
        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult glass = Cover.insert(state, level, pos, player, hand, CoverableGlass::fits);
            return glass != InteractionResult.PASS ? glass : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return hand == InteractionHand.MAIN_HAND && player.getMainHandItem().isEmpty() ? toggle(state, level, pos, player) : InteractionResult.PASS;
        }

        private static void frame(List<Box> out, int place, double[] z) {
            if (Shaped.left(place) == 0) {
                out.add(new Box(0, 0, z[0], 2, 16, z[1], FRAME, true));
            }
            if (Shaped.right(place) == 0) {
                out.add(new Box(14, 0, z[0], 16, 16, z[1], FRAME, true));
            }
            if (Shaped.up(place) == 0) {
                out.add(new Box(0, 14, z[0], 16, 16, z[1], FRAME, true));
            }
            if (Shaped.down(place) == 0) {
                out.add(new Box(0, 0, z[0], 16, 2, z[1], FRAME, true));
            }
        }

        @Override
        List<Box> openParts(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            frame(out, place, depth(state));
            return out;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            double[] z = depth(state);
            frame(out, place, z);
            boolean open = state.getValue(OPEN);
            if (open && reach(place) >= REACH) {
                return out;
            }
            int style = state.getValue(STYLE);
            // the part that opens lies inside the frame
            double x0 = Shaped.left(place) == 0 ? 2 : 0;
            double x1 = Shaped.right(place) == 0 ? 14 : 16;
            double y0 = Shaped.down(place) == 0 ? 2 : 0;
            double y1 = Shaped.up(place) == 0 ? 14 : 16;
            double a = 7;
            double b = 9;
            out.add(new Box(x0, y0, 8, x1, y1, 8, style == 5 ? LATTICE : GLASS));
            if (open || style > 0) {
                boolean post = reach(place) == 0;
                boolean meet = reach(place) == leaf(place) - 1;
                if (leftLeaf(place) ? post : meet) {
                    out.add(new Box(x0, y0, a, x0 + 1, y1, b));
                }
                if (leftLeaf(place) ? meet : post) {
                    out.add(new Box(x1 - 1, y0, a, x1, y1, b));
                }
                if (Shaped.up(place) == 0) {
                    out.add(new Box(x0, y1 - 1, a, x1, y1, b));
                }
                if (Shaped.down(place) == 0) {
                    out.add(new Box(x0, y0, a, x1, y0 + 1, b));
                }
            }
            if (style == 1) { // one pane to a block
                if (Shaped.left(place) > 0) {
                    out.add(new Box(0, y0, a, 1, y1, b));
                }
                if (Shaped.right(place) > 0) {
                    out.add(new Box(15, y0, a, 16, y1, b));
                }
                if (Shaped.down(place) > 0) {
                    out.add(new Box(x0, 0, a, x1, 1, b));
                }
                if (Shaped.up(place) > 0) {
                    out.add(new Box(x0, 15, a, x1, 16, b));
                }
            }
            if (style == 2 || style == 3) {
                out.add(new Box(x0, 7.25, 7.2, x1, 8.75, 8.8));
            }
            if (style == 2 || style == 4) {
                out.add(new Box(7.25, y0, 7.2, 8.75, y1, 8.8));
            }
            return out;
        }

        @Override
        public Vec3 moved(BlockState state, int place, Vec3 point) {
            if (!state.getValue(OPEN)) {
                return null;
            }
            Vec3 at = swing(point, place, 7, 9);
            return new Vec3(at.x + (leftLeaf(place) ? 2 : -2), at.y, at.z); // clear of the frame
        }
    }

    /** Which blocks count as glass for a window. */
    static final class CoverableGlass {
        private CoverableGlass() {
        }

        static boolean fits(BlockState state) {
            return state.is(net.minecraftforge.common.Tags.Blocks.GLASS) && Cover.canCover(state);
        }
    }
}
