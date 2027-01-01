package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** What goes with a {@link Bridge}: steps, a roof and supports. */
public final class BridgeParts {
    private BridgeParts() {
    }

    /** Adds a box, in two parts where it goes on into the block above or below, as pictures end at the edge of a block. */
    static void add(List<Shaped.Box> out, double x0, double y0, double z0, double x1, double y1, double z1, int tex) {
        for (int i = -1; i < 3; i++) {
            double a = Math.max(y0, i * 16);
            double b = Math.min(y1, i * 16 + 16);
            if (b - a > 1e-6) {
                out.add(new Shaped.Box(x0, a, z0, x1, b, z1, tex, true));
            }
        }
    }

    /** A part that {@link Shaped#moved} makes slanting. */
    private static void slant(List<Shaped.Box> out, double x0, double y0, double z0, double x1, double y1, double z1, int tex) {
        out.add(new Shaped.Box(x0, y0, z0, x1, y1, z1, tex, false));
    }

    /** Goes up by one block towards its front. Its low end is level with the top of the block below it. */
    public static class Steps extends Bridge {
        public Steps(Properties p) {
            super(p);
        }

        /** Only the sides have railings, and one may step off onto a bridge or onto ground that is as high. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            int out = posts(level, pos, state);
            for (int i = 1; i < 4 && state.getValue(STYLE) < 4; i += 2) {
                Direction way = i == 1 ? state.getValue(FACING).getClockWise() : state.getValue(FACING).getCounterClockWise();
                BlockPos beside = pos.relative(way);
                if (!bridge(level.getBlockState(beside)) && top(level, beside) < 1) {
                    out |= 1 << i;
                }
            }
            return out;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE) % 4;
            for (int i = 0; i < 4; i++) {
                double z = 12 - 4 * i;
                double top = 4 * i + 4;
                switch (style) {
                    case 0, 3 -> add(out, 0, top - 2, z, 16, top, z + 4, FRAME);
                    case 1 -> add(out, 0, top - 1, z + 0.5, 16, top, z + 3.5, FRAME);
                    default -> add(out, 0, Math.max(0, top - 8), z, 16, top, z + 4, FRAME);
                }
            }
            // the slanting parts are given as if the way up was level, 8 pixels high
            if (style == 0) {
                slant(out, 2, 2, 0, 4, 5, 16, FRAME);
                slant(out, 12, 2, 0, 14, 5, 16, FRAME);
            } else if (style == 1) {
                slant(out, 3, 5, 0, 4, 6, 16, WAX);
                slant(out, 12, 5, 0, 13, 6, 16, WAX);
            } else if (style == 3) {
                slant(out, 5, 2, 0, 11, 4.5, 16, IRON);
            }
            for (int side = 1; side < 4; side += 2) {
                boolean right = side == 1;
                if (rail(place, side)) {
                    handrail(out, style, right);
                }
                if ((place >> 8 + side & 1) == 1) {
                    rail(out, right, 0, 8, 6.5, 3, 32, 9.5, style == 3 ? IRON : FRAME, true);
                }
            }
            return out;
        }

        /** The railing at one side of steps, going up to the front. Also used for stairs, see {@link Railing}. */
        static void handrail(List<Box> out, int style, boolean right) {
            switch (style) {
                case 0 -> {
                    rail(out, right, 0.25, 8, 7, 2.25, 21, 9, FRAME, true);
                    rail(out, right, 0.75, 12, 0, 1.75, 14, 16, FRAME, false);
                    rail(out, right, 0, 19.5, 0, 2.5, 21.5, 16, FRAME, false);
                }
                case 1 -> {
                    rail(out, right, 0.25, 4, 14, 2.25, 15, 16, FRAME, true);
                    rail(out, right, 0.25, 12, 6, 2.25, 23, 8, FRAME, true);
                    rail(out, right, 0.75, 12.5, 0, 1.75, 13.5, 16, WAX, false);
                    rail(out, right, 0.75, 18.5, 0, 1.75, 19.5, 16, WAX, false);
                }
                case 2 -> {
                    rail(out, right, 0.5, 8, 0, 3.5, 16, 16, FRAME, false);
                    rail(out, right, 0.5, 16, 0, 3.5, 18, 16, FRAME, false);
                    rail(out, right, 0, 18, 0, 4, 20, 16, FRAME, false);
                }
                default -> {
                    rail(out, right, 0.5, 8, 0, 1, 16, 16, GLASS, false);
                    rail(out, right, 0.5, 16, 0, 1, 20, 16, GLASS, false);
                    rail(out, right, 0, 20, 0, 1.5, 21.5, 16, IRON, false);
                }
            }
        }

        /** A part at the left or right side, where x counts inwards. */
        static void rail(List<Box> out, boolean right, double x0, double y0, double z0, double x1, double y1, double z1, int tex, boolean straight) {
            double a = right ? 16 - x1 : x0;
            double b = right ? 16 - x0 : x1;
            if (straight) {
                add(out, a, y0, z0, b, y1, z1, tex);
            } else {
                slant(out, a, y0, z0, b, y1, z1, tex);
            }
        }

        @Override
        public Vec3 moved(BlockState state, int place, Vec3 point) {
            return point.add(0, 8 - point.z, 0);
        }

        private static VoxelShape solid(BlockState state, int place, double high, double deep) {
            List<Box> out = new ArrayList<>();
            for (int i = 0; i < 4; i++) {
                double z = 12 - 4 * i;
                double top = 4 * i + 4;
                out.add(new Box(0, Math.max(0, top - 4), z, 16, top, z + 4));
                for (int side = 1; side < 4; side += 2) {
                    if (high > 0 && Bridge.rail(place, side)) {
                        out.add(new Box(side == 1 ? 16 - deep : 0, top, z, side == 1 ? 16 : deep, top + high, z + 4));
                    }
                }
            }
            return Shaped.join(out, state.getValue(FACING), false);
        }

        private static final java.util.Map<List<Object>, VoxelShape> SOLID = new java.util.concurrent.ConcurrentHashMap<>();

        private static VoxelShape solid(BlockGetter level, BlockPos pos, BlockState state, double high, double deep) {
            int rails = high > 0 ? ((Steps) state.getBlock()).around(level, pos, state) & 15 : 0;
            return SOLID.computeIfAbsent(List.of(state, rails, high, deep), k -> solid(state, rails, high, deep));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return solid(level, pos, state, 12, state.getValue(STYLE) % 4 == 2 ? 4 : 2.5);
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return solid(level, pos, state, context instanceof EntityCollisionContext who && who.getEntity() != null ? 16 : 0, 2);
        }

        @Override
        public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
            return solid(level, pos, state, 0, 2);
        }

        /** The item tells by the face whether it goes up or down. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction look = context.getHorizontalDirection();
            return super.getStateForPlacement(context).setValue(FACING, context.getClickedFace() == Direction.DOWN ? look.getOpposite() : look);
        }

        /** Goes up where one looks, or down if one sneaks. */
        public static class Item extends PartItem {
            public Item(Block block, Properties p) {
                super(block, p, 3);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                if (context.replacingClickedOnBlock()) {
                    return super.place(context);
                }
                boolean down = context.isSecondaryUseActive();
                Direction look = context.getHorizontalDirection();
                Direction face = down ? Direction.DOWN : Direction.UP;
                BlockPos on = on(context);
                BlockState state = level.getBlockState(on);
                if (state.getBlock() instanceof Steps && state.getValue(FACING).getAxis() != look.getAxis()) { // makes them wider
                    BlockPos.MutableBlockPos to = on.mutable();
                    for (int i = 0; i < LONGEST && level.getBlockState(to).getBlock() instanceof Steps; i++) {
                        to.move(look);
                    }
                    InteractionResult done = put(context, to.immutable(), face);
                    BlockState made = level.getBlockState(to);
                    if (done.consumesAction() && made.getBlock() instanceof Steps) {
                        level.setBlock(to.immutable(), made.setValue(FACING, state.getValue(FACING)), Block.UPDATE_ALL);
                    }
                    return done;
                }
                if (bridge(state)) {
                    BlockPos end = end(level, on, look);
                    return put(context, end == null || !down ? end : end.below(), face);
                }
                BlockPos gap = on.relative(look);
                return context.getClickedFace() == Direction.UP && level.getBlockState(gap).canBeReplaced(context)
                    ? put(context, down ? gap : gap.above(), face) : super.place(context);
            }
        }
    }

    /** Covers the piece three blocks below it. Pieces beside each other make one roof, with its ridge along the longer way. */
    public static class Roof extends Bridge {
        private static final int WIDEST = 8;
        private static final VoxelShape LOW = Block.box(0, 0, 0, 16, 9, 16);
        /** Where it goes up next to this piece, those below need room for their head while they are still half under it. */
        private static final VoxelShape UNDER_HIGH = Block.box(0, 0, 0, 16, 15.25, 16);
        private static final VoxelShape HIGH = Block.box(0, 15.25, 0, 16, 16, 16);

        public Roof(Properties p) {
            super(p);
        }

        private static boolean roof(BlockGetter level, BlockPos pos) {
            return level.getBlockState(pos).getBlock() instanceof Roof;
        }

        /** How many pieces there are that way, up and down along steps. */
        private static int run(BlockGetter level, BlockPos pos, Direction way, boolean level0) {
            int n = 0;
            for (BlockPos at = pos; n < WIDEST; n++) {
                at = at.relative(way);
                if (!roof(level, at)) {
                    if (level0) {
                        break;
                    } else if (roof(level, at.above())) {
                        at = at.above();
                    } else if (roof(level, at.below())) {
                        at = at.below();
                    } else {
                        break;
                    }
                }
            }
            return n;
        }

        /** The way of the ridge. */
        private static Direction ridge(BlockGetter level, BlockPos pos, BlockState state) {
            Direction way = state.getValue(FACING);
            Direction other = way.getClockWise();
            int along = run(level, pos, way, false) + run(level, pos, way.getOpposite(), false);
            int across = run(level, pos, other, false) + run(level, pos, other.getOpposite(), false);
            return across > along ? other : way;
        }

        /** One bit for each side of a roof that stands on a post there, by the number of the direction. */
        static int posts(BlockGetter level, BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof Roof) || !bridge(level.getBlockState(pos.below(ROOF)))) {
                return 0;
            }
            Direction way = ridge(level, pos, state);
            boolean end = run(level, pos, way, false) == 0 || run(level, pos, way.getOpposite(), false) == 0;
            if (!end && (pos.get(way.getAxis()) & 1) == 1) {
                return 0;
            }
            int out = 0;
            for (Direction side : new Direction[] {way.getClockWise(), way.getCounterClockWise()}) {
                if (!roof(level, pos.relative(side))) {
                    out |= 1 << side.get2DDataValue();
                }
            }
            return out;
        }

        /** 4 bits each for the pieces to the left and right, whether it is turned, and its posts left and right. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            Direction way = ridge(level, pos, state);
            Direction left = way.getCounterClockWise();
            Direction right = way.getClockWise();
            int posts = posts(level, pos);
            return run(level, pos, left, true) | run(level, pos, right, true) << 4 | (way == state.getValue(FACING) ? 0 : 1 << 8)
                | (posts >> left.get2DDataValue() & 1) << 9 | (posts >> right.get2DDataValue() & 1) << 10;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> flat = new ArrayList<>();
            int style = state.getValue(STYLE) % 4;
            int left = place & 15;
            int right = place >> 4 & 15;
            double under = 10; // where the posts end
            switch (style) {
                case 0, 1 -> {
                    under = 7;
                    for (int i = 0; i < 4; i++) { // one strip after the other, higher towards the middle
                        double high = 6 + Math.min(Math.min(left * 16 + 4 * i, right * 16 + 12 - 4 * i), 48) / 2.0;
                        if (style == 0) {
                            add(flat, 4 * i, high, 0, 4 * i + 4, high + 3, 16, FRAME);
                        } else { // loose boards
                            add(flat, 4 * i + 0.25, high + 0.5, 0, 4 * i + 3.75, high + 2, 16, FRAME);
                        }
                    }
                    if (style == 1) { // that lie on rafters
                        for (int i = 0; i < 4; i++) {
                            double high = 6 + Math.min(Math.min(left * 16 + 4 * i, right * 16 + 12 - 4 * i), 48) / 2.0;
                            add(flat, 4 * i, high - 1.5, 7, 4 * i + 4, high + 0.5, 9, FRAME);
                        }
                    }
                }
                case 2 -> {
                    add(flat, 0, 10, 0, 16, 13, 16, FRAME);
                    if (left == 0) {
                        add(flat, 0, 13, 0, 3, 15, 16, FRAME);
                    }
                    if (right == 0) {
                        add(flat, 13, 13, 0, 16, 15, 16, FRAME);
                    }
                }
                default -> {
                    add(flat, 0, 11, 0, 16, 12, 16, GLASS);
                    add(flat, 0, 10, 7.25, 16, 11, 8.75, IRON);
                    if (left == 0) {
                        add(flat, 0, 10, 0, 1.5, 13, 16, IRON);
                    }
                    if (right == 0) {
                        add(flat, 14.5, 10, 0, 16, 13, 16, IRON);
                    }
                }
            }
            int tex = style == 3 ? IRON : FRAME;
            add(flat, 0, 0, 7, 16, 2, 9, tex); // for lamps to hang from
            if (left == 0) {
                add(flat, 0, (place >> 9 & 1) == 1 ? -16 : 0, 6.5, 3, under, 9.5, tex);
            }
            if (right == 0) {
                add(flat, 13, (place >> 10 & 1) == 1 ? -16 : 0, 6.5, 16, under, 9.5, tex);
            }
            if ((place >> 8 & 1) == 0) {
                return flat;
            }
            List<Box> out = new ArrayList<>();
            for (Box b : flat) {
                out.add(turn(1, b.x0(), b.y0(), b.z0(), b.x1(), b.y1(), b.z1(), b.tex()));
            }
            return out;
        }

        @Override
        public int inHand() {
            return 0;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Shaped.shape(state, around(level, pos, state) & 0x1FF);
        }

        /** Nothing below the boards, or one would hit one's head on the steps. Who looks for a way may go on below it. */
        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            if (!(context instanceof EntityCollisionContext who) || who.getEntity() == null) {
                return Shapes.empty();
            }
            boolean climbs = false;
            for (Direction way : Direction.Plane.HORIZONTAL) {
                climbs |= roof(level, pos.relative(way).above());
            }
            VoxelShape shape = getShape(state, level, pos, context);
            return climbs ? Shapes.or(HIGH, Shapes.join(shape, UNDER_HIGH, BooleanOp.ONLY_FIRST)) : Shapes.join(shape, LOW, BooleanOp.ONLY_FIRST);
        }

        /** Or none would walk down steps with a roof, where it is as high as their head was one step before. */
        @Override
        public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
            return type == PathComputationType.LAND || super.isPathfindable(state, level, pos, type);
        }

        @Override
        public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
            return Shapes.block();
        }

        @Override
        protected BlockPos like(BlockGetter level, BlockPos pos, Direction look) {
            for (Direction way : new Direction[] {look.getOpposite(), look.getClockWise(), look.getCounterClockWise(), look}) {
                for (int up : new int[] {0, -1, 1}) {
                    if (roof(level, pos.relative(way).above(up))) {
                        return pos.relative(way).above(up);
                    }
                }
            }
            return null;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = super.getStateForPlacement(context);
            BlockState below = context.getLevel().getBlockState(context.getClickedPos().below(ROOF));
            return bridge(below) ? state.setValue(FACING, below.getValue(FACING)).setValue(STYLE, below.getValue(STYLE)) : state;
        }

        /** The form reaches further than the blocks next to it, which is as far as the game looks when one of them changes. */
        static void redraw(Level level, BlockPos pos) {
            for (int down = 0; down <= ROOF; down += ROOF) {
                for (Direction way : Direction.Plane.HORIZONTAL) {
                    BlockPos at = pos.below(down).relative(way, WIDEST);
                    BlockState state = level.getBlockState(at);
                    level.sendBlockUpdated(at, state, state, Block.UPDATE_ALL);
                }
            }
        }

        /** Used on a bridge it covers that piece, or the next one that way that has no roof yet. */
        public static class Item extends PartItem {
            public Item(Block block, Properties p) {
                super(block, p, 2);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                BlockPos at = on(context);
                if (context.isSecondaryUseActive() || context.replacingClickedOnBlock() || !bridge(level.getBlockState(at))) {
                    return super.place(context);
                }
                for (int i = 0; i < LONGEST && at != null; i++) {
                    if (!roof(level, at.above(ROOF))) {
                        return put(context, at.above(ROOF), Direction.UP);
                    }
                    at = next(level, at, context.getHorizontalDirection());
                }
                return InteractionResult.FAIL;
            }
        }
    }

    /** Holds a bridge up: on legs down to the ground, with struts from the bank, or hanging below it. */
    public static class Support extends Bridge {
        private static final int TOP = 1;
        private static final int STEPS = 2;
        private static final int LEGS = 4;
        private static final int FOOT = 8;
        private static final int LEFT = 16;
        private static final int RIGHT = 32;
        private static final int FRONT = 64;
        private static final int BACK = 128;

        public Support(Properties p) {
            super(p);
        }

        private static boolean support(BlockState state) {
            return state.getBlock() instanceof Support;
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            BlockState above = level.getBlockState(pos.above());
            BlockState below = level.getBlockState(pos.below());
            Direction front = state.getValue(FACING);
            int out = 0;
            if (bridge(above)) {
                out |= above.getBlock() instanceof Steps ? STEPS : TOP;
            }
            boolean ground = !support(below) && !below.getCollisionShape(level, pos.below()).isEmpty();
            if (ground || support(below) || out == 0) {
                out |= LEGS | (ground ? FOOT : 0);
            }
            out |= support(level.getBlockState(pos.relative(front.getCounterClockWise()))) ? LEFT : 0;
            out |= support(level.getBlockState(pos.relative(front.getClockWise()))) ? RIGHT : 0;
            if ((out & (LEGS | TOP)) == TOP) { // the bank is what holds it then
                out |= level.getBlockState(pos.relative(front)).isFaceSturdy(level, pos.relative(front), front.getOpposite()) ? FRONT : 0;
                out |= level.getBlockState(pos.relative(front.getOpposite())).isFaceSturdy(level, pos.relative(front.getOpposite()), front) ? BACK : 0;
            }
            return out;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE) % 4;
            int tex = style == 3 ? IRON : FRAME;
            double wide = style == 1 ? 2 : style == 2 ? 5 : 3;
            double deep = style == 1 ? 7 : style == 2 ? 4 : 6.5;
            boolean top = (place & TOP) != 0;
            boolean bank = (place & (FRONT | BACK)) != 0;
            double high = top ? 28 : (place & STEPS) != 0 ? 21 : 16;
            double low = (place & LEGS) != 0 ? 0 : 17;
            boolean[] legs = {(place & LEFT) == 0, (place & RIGHT) == 0};
            for (int i = 0; i < 2; i++) {
                if (!legs[i]) {
                    continue;
                }
                double x = i == 0 ? 0.5 : 15.5 - wide;
                if (!bank && high > low) {
                    add(out, x, low, deep, x + wide, high, 16 - deep, tex);
                }
                if ((place & FOOT) != 0 && style != 1) {
                    add(out, Math.max(0, x - 1), 0, deep - 1, Math.min(16, x + wide + 1), 2, 17 - deep, tex);
                }
                if (top) { // slanting, see below
                    double a = x + (wide - 2) / 2;
                    if (bank) {
                        slant(out, a, 4, 0, a + 2, 7, 16, tex);
                    } else {
                        slant(out, a, 17, 0, a + 2, 20, 8, tex);
                        slant(out, a, 17, 8, a + 2, 20, 16, tex);
                    }
                }
            }
            double from = legs[0] ? 0.5 + wide : 0;
            double to = legs[1] ? 15.5 - wide : 16;
            if (bank) {
                double z = (place & FRONT) != 0 ? 13 : 0;
                add(out, 0, 25, z, 16, 28, z + 3, tex);
            } else if (to > from) {
                if (style == 2 && (place & LEGS) != 0) { // a wall between the piers
                    add(out, from, 0, 6, to, high, 10, FRAME);
                } else {
                    double y = top ? 17 : 7;
                    add(out, from, y, 7, to, y + 2, 9, tex);
                }
                if (top) {
                    add(out, from, 26, 7, to, 28, 9, tex);
                }
            }
            return out;
        }

        /** Struts go up from the legs to both sides, or from the foot of the bank to the far side. */
        @Override
        public Vec3 moved(BlockState state, int place, Vec3 point) {
            double up = (place & FRONT) != 0 ? point.z * 21 / 16 : (place & BACK) != 0 ? (16 - point.z) * 21 / 16 : Math.abs(point.z - 8);
            return point.add(0, up, 0);
        }

        @Override
        public int inHand() {
            return LEGS | FOOT;
        }

        /** Without what slants: no one should get caught on a strut. */
        private VoxelShape solid(BlockState state, int place) {
            return MADE.computeIfAbsent(new Key(state, place), k -> {
                List<Box> out = new ArrayList<>(boxes(state, place));
                out.removeIf(b -> !b.fixed());
                return Shaped.join(out, state.getValue(FACING), false);
            });
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return solid(state, around(level, pos, state));
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return context instanceof EntityCollisionContext who && who.getEntity() != null ? solid(state, around(level, pos, state)) : solid(state, legs(level, pos));
        }

        /**
         * What neighbours may ask for must not ask them back for their form, or two blocks go on asking each other until
         * the game stops. This looks only at which blocks there are. The same goes for all other blocks of this mod.
         */
        private static int legs(BlockGetter level, BlockPos pos) {
            BlockState above = level.getBlockState(pos.above());
            return LEGS | (!bridge(above) ? 0 : above.getBlock() instanceof Steps ? STEPS : TOP);
        }

        @Override
        public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
            return solid(state, legs(level, pos));
        }

        @Override
        protected BlockPos like(BlockGetter level, BlockPos pos, Direction look) {
            return level.getBlockState(pos.above()).getBlock() instanceof Bridge ? pos.above() : null;
        }

        /** Used on a bridge it goes down to the ground at once, as far as there are enough. Sneaking makes only one. */
        public static class Item extends PartItem {
            private static final int DEEPEST = 32;

            public Item(Block block, Properties p) {
                super(block, p, 2);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                Level level = context.getLevel();
                BlockPos on = on(context);
                if (context.replacingClickedOnBlock() || !bridge(level.getBlockState(on)) && !support(level.getBlockState(on))) {
                    return super.place(context);
                }
                BlockPos first = on.below();
                while (support(level.getBlockState(first))) {
                    first = first.below();
                }
                int many = 0;
                while (many <= DEEPEST && level.isInWorldBounds(first.below(many)) && level.getBlockState(first.below(many)).canBeReplaced(context)) {
                    many++;
                }
                if (context.isSecondaryUseActive() || many > DEEPEST || !level.isInWorldBounds(first.below(many))) {
                    many = 1; // no ground to stand on
                }
                InteractionResult done = put(context, first, Direction.UP);
                for (int i = 1; i < many && done.consumesAction() && !context.getItemInHand().isEmpty(); i++) {
                    if (!put(context, first.below(i), Direction.UP).consumesAction()) {
                        break;
                    }
                }
                return done;
            }
        }
    }
}
