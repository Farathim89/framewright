package com.framewright;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.*;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.*;

import com.framewright.Cover.Coverable;

/** All the blocks. The looks are shared and live in {@link Cover}; only what differs is here. */
public final class Blocks extends net.minecraft.world.level.block.Blocks {
    private static final VoxelShape[] SLABS = sides(8);
    /** Lies against the side opposite to where it faces. */
    private static final VoxelShape[] TILES = opposite(sides(1));
    private static final VoxelShape POT = Block.box(5, 0, 5, 11, 6, 11);
    private static final VoxelShape[] TORCHES = {POT, Block.box(6, 0, 6, 10, 10, 10), Block.box(5.5, 3, 11, 10.5, 13, 16),
        Block.box(5.5, 3, 0, 10.5, 13, 5), Block.box(11, 3, 5.5, 16, 13, 10.5), Block.box(0, 3, 5.5, 5, 13, 10.5)};

    /** How a slope lies. */
    public enum Lie implements StringRepresentable {
        BOTTOM, TOP, SIDE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(Locale.ROOT);
        }
    }

    interface Height {
        double at(double x, double z);
    }

    private static VoxelShape[] sides(double thick) {
        return new VoxelShape[] {Block.box(0, 0, 0, 16, thick, 16), Block.box(0, 16 - thick, 0, 16, 16, 16), Block.box(0, 0, 0, 16, 16, thick),
            Block.box(0, 0, 16 - thick, 16, 16, 16), Block.box(0, 0, 0, thick, 16, 16), Block.box(16 - thick, 0, 0, 16, 16, 16)};
    }

    private static VoxelShape[] opposite(VoxelShape[] in) {
        return new VoxelShape[] {in[1], in[0], in[3], in[2], in[5], in[4]};
    }

    static boolean hanging(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        return face == Direction.DOWN || face != Direction.UP && context.getClickLocation().y - context.getClickedPos().getY() > 0.5;
    }

    /** For blocks whose mass lies in a corner: puts it in the one the player looks at. */
    static Direction cornerFacing(BlockPlaceContext context) {
        float turn = Mth.positiveModulo(context.getRotation(), 360); // 0 south, 90 west, 180 north, 270 east
        return turn < 90 ? Direction.WEST : turn < 180 ? Direction.NORTH : turn < 270 ? Direction.EAST : Direction.SOUTH;
    }

    /** The side a click on a sloped block means: its steps are not sides of their own. */
    static Direction slopeSide(BlockPos pos, BlockHitResult hit, boolean top) {
        Direction way = hit.getDirection();
        net.minecraft.world.phys.Vec3 at = hit.getLocation().subtract(net.minecraft.world.phys.Vec3.atCenterOf(pos));
        double out = at.x * way.getStepX() + at.y * way.getStepY() + at.z * way.getStepZ();
        return out > 0.499 ? way : top ? Direction.DOWN : Direction.UP;
    }

    /** From a spot in the world to the same spot on the shape that faces north. */
    public static double[] unturn(Direction facing, double x, double z) {
        return switch (facing) {
            case EAST -> new double[] {z, 1 - x};
            case SOUTH -> new double[] {1 - x, 1 - z};
            case WEST -> new double[] {1 - z, x};
            default -> new double[] {x, z};
        };
    }

    /** Small steps that follow a sloped surface, low enough to walk up. */
    static VoxelShape steps(Height height, boolean top) {
        VoxelShape out = Shapes.empty();
        for (int i = 0; i < 8; i++) {
            int from = 0;
            double last = Math.min(1, height.at((i + 0.5) / 8, 0.5 / 8));
            for (int j = 1; j <= 8; j++) {
                double h = j == 8 ? -1 : Math.min(1, height.at((i + 0.5) / 8, (j + 0.5) / 8));
                if (Math.abs(h - last) > 1e-6) {
                    if (last > 1e-3) {
                        out = Shapes.joinUnoptimized(out, Shapes.box(i / 8.0, top ? 1 - last : 0, from / 8.0, (i + 1) / 8.0, top ? 1 : last, j / 8.0), BooleanOp.OR);
                    }
                    from = j;
                    last = h;
                }
            }
        }
        return out.optimize();
    }

    /** Redstone beside the block and beside everything it touches needs to look again. */
    static void wake(Level level, BlockPos pos, Block block) {
        level.updateNeighborsAt(pos, block);
        for (Direction side : Direction.values()) {
            level.updateNeighborsAt(pos.relative(side), block);
        }
    }

    /** The full block. The hammer turns it into a slab on any side. */
    public static class Cube extends Block implements Coverable {
        /** 0 is a full block, 1 to 6 a slab lying against that side. */
        public static final IntegerProperty SHAPE = IntegerProperty.create("shape", 0, 6);
        /** Full block under a cover that lets no light through. */
        public static final BooleanProperty SOLID = BooleanProperty.create("solid");

        public Cube(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(SHAPE, 0).setValue(SOLID, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, SHAPE, SOLID);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.cycle(SHAPE);
            return covered(next, entity);
        }

        @Override
        public BlockState covered(BlockState state, CoverEntity entity) {
            boolean solid = state.getValue(SHAPE) == 0;
            for (Direction way : Direction.values()) {
                BlockState look = entity.look().coverOn(way);
                solid &= look != null && look.canOcclude();
            }
            return state.setValue(SOLID, solid);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return state.getValue(SHAPE) == 0 ? Shapes.block() : SLABS[state.getValue(SHAPE) - 1];
        }

        @Override
        public int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
            return state.getValue(SOLID) ? 15 : 0;
        }

        @Override
        public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
            return !state.getValue(SOLID);
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            int shape = state.getValue(SHAPE);
            return shape == 0 ? state : state.setValue(SHAPE, rotation.rotate(Direction.values()[shape - 1]).ordinal() + 1);
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            int shape = state.getValue(SHAPE);
            return shape == 0 ? state : state.setValue(SHAPE, mirror.mirror(Direction.values()[shape - 1]).ordinal() + 1);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** The four slopes that have a direction. */
    public static class Slope extends Block implements Coverable {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        public static final EnumProperty<Lie> LIE = EnumProperty.create("lie", Lie.class);
        public final SlopeShape shape;
        private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

        public Slope(Properties p, SlopeShape shape) {
            super(p);
            this.shape = shape;
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(FACING, Direction.NORTH).setValue(LIE, Lie.BOTTOM));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, FACING, LIE);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            if (state.getValue(FACING) != Direction.WEST) {
                return state.setValue(FACING, state.getValue(FACING).getClockWise());
            }
            Lie next = state.cycle(LIE).getValue(LIE);
            next = next == Lie.SIDE && shape != SlopeShape.SLOPE ? Lie.BOTTOM : next;
            return state.setValue(FACING, Direction.NORTH).setValue(LIE, next);
        }

        private boolean corner(BlockState state) {
            return shape == SlopeShape.INNER || shape == SlopeShape.OUTER || state.getValue(LIE) == Lie.SIDE;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState().setValue(LIE, hanging(context) ? Lie.TOP : Lie.BOTTOM);
            Direction facing = context.getHorizontalDirection();
            if (corner(state)) {
                facing = cornerFacing(context);
            }
            return state.setValue(FACING, facing);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return shapes.computeIfAbsent(state, s -> steps((x, z) -> {
                double[] at = unturn(s.getValue(FACING), x, z);
                return s.getValue(LIE) == Lie.SIDE ? at[0] + at[1] <= 1 ? 1 : 0 : shape.height(at[0], at[1]);
            }, s.getValue(LIE) == Lie.TOP));
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            Direction facing = state.getValue(FACING);
            if (mirror == Mirror.NONE || !corner(state)) {
                return state.setValue(FACING, mirror.mirror(facing));
            }
            // corners: north is NW, east NE, south SE, west SW
            boolean even = facing == Direction.NORTH || facing == Direction.SOUTH;
            return state.setValue(FACING, (mirror == Mirror.FRONT_BACK) == even ? facing.getClockWise() : facing.getCounterClockWise());
        }

        @Override
        public Direction side(BlockState state, BlockPos pos, BlockHitResult hit) {
            Direction way = slopeSide(pos, hit, state.getValue(LIE) == Lie.TOP);
            if (state.getValue(LIE) != Lie.SIDE || way == hit.getDirection()) {
                return way;
            }
            return switch (state.getValue(FACING)) { // the cut face counts as the one the picture on it is laid for
                case NORTH, EAST -> Direction.SOUTH;
                default -> Direction.NORTH;
            };
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** A roof ridge that joins the ridges beside it. */
    public static class Ridge extends Block implements Coverable {
        public static final BooleanProperty TOP = BooleanProperty.create("top");
        private final Map<BlockState, VoxelShape> shapes = new ConcurrentHashMap<>();

        public Ridge(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(TOP, false).setValue(PipeBlock.NORTH, false).setValue(PipeBlock.EAST, false).setValue(PipeBlock.SOUTH, false)
                .setValue(PipeBlock.WEST, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, TOP, PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return connect(state.cycle(TOP), level, pos);
        }

        private static boolean joins(BlockState state, BlockState other, Direction side) {
            if (other.getBlock() instanceof Ridge) {
                return other.getValue(TOP) == state.getValue(TOP);
            }
            return other.getBlock() instanceof Slope slope && slope.shape == SlopeShape.JUNCTION && other.getValue(Slope.FACING) == side
                && other.getValue(Slope.LIE) == (state.getValue(TOP) ? Lie.TOP : Lie.BOTTOM);
        }

        private static BlockState connect(BlockState state, BlockGetter level, BlockPos pos) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), joins(state, level.getBlockState(pos.relative(side)), side));
            }
            return state;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return connect(defaultBlockState().setValue(TOP, hanging(context)), context.getLevel(), context.getClickedPos());
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return side.getAxis().isVertical() ? state : state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side), joins(state, other, side));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return shapes.computeIfAbsent(state, s -> steps((x, z) -> SlopeShape.ridge(x, z, s.getValue(PipeBlock.NORTH), s.getValue(PipeBlock.EAST),
                s.getValue(PipeBlock.SOUTH), s.getValue(PipeBlock.WEST)), s.getValue(TOP)));
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            BlockState out = state;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                out = out.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(rotation.rotate(side)), state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)));
            }
            return out;
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            BlockState out = state;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                out = out.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(mirror.mirror(side)), state.getValue(PipeBlock.PROPERTY_BY_DIRECTION.get(side)));
            }
            return out;
        }

        @Override
        public Direction side(BlockState state, BlockPos pos, BlockHitResult hit) {
            return slopeSide(pos, hit, state.getValue(TOP));
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** A block whose four corners can be lowered one by one. */
    public static class Adjustable extends Block implements Coverable {
        public static final BooleanProperty TOP = BooleanProperty.create("top");
        private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();

        public Adjustable(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(TOP, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, TOP);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            move(pos, hit, entity, state.getValue(TOP), -1);
            return state;
        }

        /** Moves the corner nearest to the click by one pixel. */
        public static void move(BlockPos pos, HitResult hit, CoverEntity entity, boolean top, int by) {
            int corner = (hit.getLocation().x - pos.getX() > 0.5 ? 1 : 0) + (hit.getLocation().z - pos.getZ() > 0.5 ? 2 : 0);
            int old = entity.look().corners() >> corner * 4 & 15;
            int now = Mth.clamp(old + by, 0, 15);
            entity.setCorners(entity.look().corners() & ~(15 << corner * 4) | now << corner * 4);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(TOP, hanging(context));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            CoverEntity entity = Cover.at(level, pos);
            int corners = entity == null ? 0xFFFF : entity.look().corners();
            if (corners == 0xFFFF) {
                return Shapes.block();
            }
            if (SHAPES.size() > 4000) {
                SHAPES.clear();
            }
            return SHAPES.computeIfAbsent(corners | (state.getValue(TOP) ? 1 << 16 : 0), k -> {
                double nw = ((k & 15) + 1) / 16.0, ne = ((k >> 4 & 15) + 1) / 16.0, sw = ((k >> 8 & 15) + 1) / 16.0, se = ((k >> 12 & 15) + 1) / 16.0;
                return steps((x, z) -> (nw * (1 - x) + ne * x) * (1 - z) + (sw * (1 - x) + se * x) * z, k >> 16 == 1);
            });
        }

        @Override
        public Direction side(BlockState state, BlockPos pos, BlockHitResult hit) {
            return slopeSide(pos, hit, state.getValue(TOP));
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Stairs extends StairBlock implements Coverable {
        public Stairs(Properties p) {
            super(() -> Blocks.OAK_PLANKS.defaultBlockState(), p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            // turn, then flip upside down
            return state.getValue(FACING) == Direction.WEST ? state.cycle(HALF).setValue(FACING, Direction.NORTH)
                : state.setValue(FACING, state.getValue(FACING).getClockWise());
        }

        /** The vanilla stairs pass this on to the block they are made of, which would leave our data behind. */
        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(state, level, pos, next, moving);
            if (!state.is(next.getBlock())) {
                level.removeBlockEntity(pos);
            }
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** Fence, picket fence or solid railing. */
    public static class Fence extends FenceBlock implements Coverable {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Fence(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, STYLE);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** Joins other walls, and is joined by them, like the walls Minecraft has. */
    public static class Wall extends WallBlock implements Coverable {
        /** With posts only where Minecraft puts them, or in every block. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 1);

        public Wall(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, STYLE);
        }

        /** The class below made its shapes before our own properties had their defaults, so it only knows their first values. */
        private BlockState known(BlockState state) {
            BlockState first = getStateDefinition().any();
            return state.setValue(Cover.GLOW, first.getValue(Cover.GLOW)).setValue(STYLE, first.getValue(STYLE));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return super.getShape(known(state), level, pos, context);
        }

        @Override
        public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return super.getCollisionShape(known(state), level, pos, context);
        }

        private static BlockState posts(BlockState state) {
            return state.getValue(STYLE) == 1 ? state.setValue(UP, true) : state;
        }

        /** Goes on in the style of the wall it is added to. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = super.getStateForPlacement(context);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockState next = context.getLevel().getBlockState(context.getClickedPos().relative(side));
                if (next.is(this) && next.getValue(STYLE) == 1) {
                    return posts(state.setValue(STYLE, 1));
                }
            }
            return state;
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return posts(super.updateShape(state, side, other, level, pos, otherPos));
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockPos above = pos.above();
            return updateShape(state.cycle(STYLE), Direction.UP, level.getBlockState(above), level, pos, above);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Gate extends FenceGateBlock implements Coverable {
        public Gate(Properties p) {
            super(p, WoodType.OAK);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Door extends DoorBlock implements Coverable {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 5);

        public Door(Properties p) {
            super(p, BlockSetType.OAK);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, STYLE);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.cycle(STYLE);
            BlockPos twin = twin(state, pos);
            if (level.getBlockState(twin).is(this)) {
                level.setBlock(twin, level.getBlockState(twin).setValue(STYLE, next.getValue(STYLE)), Block.UPDATE_ALL);
            }
            return next;
        }

        @Override
        public BlockPos twin(BlockState state, BlockPos pos) {
            return state.getValue(HALF) == DoubleBlockHalf.LOWER ? pos.above() : pos.below();
        }

        @Override
        public boolean dropsItself(BlockState state) {
            return state.getValue(HALF) == DoubleBlockHalf.LOWER;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Trapdoor extends TrapDoorBlock implements Coverable {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 4);

        public Trapdoor(Properties p) {
            super(p, BlockSetType.OAK);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, STYLE);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Ladder extends LadderBlock implements Coverable {
        public Ladder(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public boolean joins() {
            return false;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** The hammer swaps when it gives a redstone signal. */
    public static class Button extends ButtonBlock implements Coverable {
        public static final BooleanProperty INVERTED = BlockStateProperties.INVERTED;

        public Button(Properties p) {
            super(p, BlockSetType.OAK, 30, true);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(INVERTED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, INVERTED);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            Cover.say(player, state.getValue(INVERTED) ? "normal" : "inverted");
            return state.cycle(INVERTED);
        }

        private static BlockState seen(BlockState state) {
            return state.getValue(INVERTED) ? state.cycle(POWERED) : state;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(state, level, pos, old, moving);
            if (old.is(this) && old.getValue(INVERTED) != state.getValue(INVERTED)) {
                wake(level, pos, this);
            }
        }

        @Override
        public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return super.getSignal(seen(state), level, pos, side);
        }

        @Override
        public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return super.getDirectSignal(seen(state), level, pos, side);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(seen(state), level, pos, next, moving);
        }

        @Override
        public boolean joins() {
            return false;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** The hammer swaps when it gives a redstone signal. */
    public static class Lever extends LeverBlock implements Coverable {
        public static final BooleanProperty INVERTED = BlockStateProperties.INVERTED;

        public Lever(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(INVERTED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, INVERTED);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            Cover.say(player, state.getValue(INVERTED) ? "normal" : "inverted");
            return state.cycle(INVERTED);
        }

        private static BlockState seen(BlockState state) {
            return state.getValue(INVERTED) ? state.cycle(POWERED) : state;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(state, level, pos, old, moving);
            if (old.is(this) && old.getValue(INVERTED) != state.getValue(INVERTED)) {
                wake(level, pos, this);
            }
        }

        @Override
        public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return super.getSignal(seen(state), level, pos, side);
        }

        @Override
        public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return super.getDirectSignal(seen(state), level, pos, side);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(seen(state), level, pos, next, moving);
        }

        @Override
        public boolean joins() {
            return false;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** The hammer picks who can press it. */
    public static class Plate extends PressurePlateBlock implements Coverable {
        public static final BooleanProperty INVERTED = BlockStateProperties.INVERTED;
        /** 0 everything, 1 players, 2 monsters, 3 animals. */
        public static final IntegerProperty TRIGGER = IntegerProperty.create("trigger", 0, 3);

        public Plate(Properties p) {
            super(Sensitivity.EVERYTHING, p, BlockSetType.OAK);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(INVERTED, false).setValue(TRIGGER, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, INVERTED, TRIGGER);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.cycle(TRIGGER);
            next = next.getValue(TRIGGER) == 0 ? next.cycle(INVERTED) : next;
            Cover.say(player, "trigger" + next.getValue(TRIGGER) + (next.getValue(INVERTED) ? "_inverted" : ""));
            return next;
        }

        private static BlockState seen(BlockState state) {
            return state.getValue(INVERTED) ? state.cycle(POWERED) : state;
        }

        @Override
        protected int getSignalStrength(Level level, BlockPos pos) {
            BlockState state = level.getBlockState(pos);
            Class<? extends Entity> who = switch (state.is(this) ? state.getValue(TRIGGER) : 0) {
                case 1 -> Player.class;
                case 2 -> Monster.class;
                case 3 -> Animal.class;
                default -> Entity.class;
            };
            return getEntityCount(level, TOUCH_AABB.move(pos), who) > 0 ? 15 : 0;
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(state, level, pos, old, moving);
            if (old.is(this) && old.getValue(INVERTED) != state.getValue(INVERTED)) {
                wake(level, pos, this);
            }
        }

        @Override
        public int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return super.getSignal(seen(state), level, pos, side);
        }

        @Override
        public int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
            return super.getDirectSignal(seen(state), level, pos, side);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(seen(state), level, pos, next, moving);
        }

        @Override
        public boolean joins() {
            return false;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Daylight extends DaylightDetectorBlock implements Coverable {
        public Daylight(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new CoverEntity.Daylight(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide || !level.dimensionType().hasSkyLight() ? null : (l, pos, s, entity) -> {
                if (l.getGameTime() % 20 == 0) {
                    measure(l, pos, s);
                }
            };
        }

        /** Same sum as the vanilla daylight detector, whose own method is private. */
        private static void measure(Level level, BlockPos pos, BlockState state) {
            int light = level.getBrightness(LightLayer.SKY, pos) - level.getSkyDarken();
            if (state.getValue(INVERTED)) {
                light = 15 - light;
            } else if (light > 0) {
                float angle = level.getSunAngle(1.0F);
                angle += ((angle < (float) Math.PI ? 0.0F : (float) Math.PI * 2) - angle) * 0.2F;
                light = Math.round(light * Mth.cos(angle));
            }
            light = Mth.clamp(light, 0, 15);
            if (state.getValue(POWER) != light) {
                level.setBlock(pos, state.setValue(POWER, light), Block.UPDATE_ALL);
            }
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** Torch or lantern. */
    public static class Torch extends Block implements Coverable {
        /** Up stands on the ground, the others hang on the wall behind them. */
        public static final DirectionProperty FACING = DirectionProperty.create("facing", d -> d != Direction.DOWN);
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 1);

        public Torch(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING, STYLE);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return TORCHES[state.getValue(FACING).ordinal()];
        }

        @Override
        public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
            Direction facing = state.getValue(FACING);
            BlockPos behind = pos.relative(facing.getOpposite());
            return facing == Direction.UP ? canSupportCenter(level, behind, Direction.UP) : level.getBlockState(behind).isFaceSturdy(level, behind, facing);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState();
            if (context.getClickedFace() != Direction.DOWN) {
                BlockState clicked = state.setValue(FACING, context.getClickedFace());
                if (clicked.canSurvive(context.getLevel(), context.getClickedPos())) {
                    return clicked;
                }
            }
            for (Direction side : FACING.getPossibleValues()) {
                if (state.setValue(FACING, side).canSurvive(context.getLevel(), context.getClickedPos())) {
                    return state.setValue(FACING, side);
                }
            }
            return null;
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return side == state.getValue(FACING).getOpposite() && !state.canSurvive(level, pos) ? Blocks.AIR.defaultBlockState() : state;
        }

        @Override
        public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
            if (state.getValue(STYLE) == 0) {
                Direction facing = state.getValue(FACING);
                double off = facing == Direction.UP ? 0 : -0.27;
                double x = pos.getX() + 0.5 + off * facing.getStepX();
                double y = pos.getY() + (facing == Direction.UP ? 0.7 : 0.92);
                double z = pos.getZ() + 0.5 + off * facing.getStepZ();
                level.addParticle(ParticleTypes.SMOKE, x, y, z, 0, 0, 0);
                level.addParticle(ParticleTypes.FLAME, x, y, z, 0, 0, 0);
            }
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }

        @Override
        public boolean joins() {
            return false;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Pot extends Block implements Coverable {
        public Pot(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return POT;
        }

        private InteractionResult plant(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand) {
            CoverEntity entity = Cover.at(level, pos);
            ItemStack held = player.getItemInHand(hand);
            if (entity == null || !player.mayBuild()) {
                return InteractionResult.PASS;
            }
            if (held.isEmpty() && entity.look().insert() != null) {
                if (!level.isClientSide) {
                    Cover.giveBack(level, player, entity.insertItem().copy());
                    entity.setInsert(null, ItemStack.EMPTY);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (entity.look().insert() == null && held.getItem() instanceof BlockItem item && fits(item.getBlock())) {
                if (!level.isClientSide) {
                    entity.setInsert(item.getBlock().defaultBlockState(), held);
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                    Cover.sound(level, pos, SoundType.GRASS);
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            return InteractionResult.PASS;
        }

        /** Small plants from any mod, and whatever the vanilla pot takes. */
        private static boolean fits(Block block) {
            return block instanceof BushBlock && !(block instanceof DoublePlantBlock) && !block.defaultBlockState().hasBlockEntity()
                || ((FlowerPotBlock) Blocks.FLOWER_POT).getFullPotsView().containsKey(BuiltInRegistries.BLOCK.getKey(block));
        }

        @Override
        public boolean joins() {
            return false;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : plant(state, level, pos, player, hand);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** The cover goes on the frame, the dye on the blanket. */
    public static class Bed extends BedBlock implements Coverable {
        public Bed(Properties p) {
            super(DyeColor.WHITE, p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new CoverEntity(pos, state);
        }

        @Override
        public RenderShape getRenderShape(BlockState state) {
            return RenderShape.MODEL;
        }

        @Override
        public BlockPos twin(BlockState state, BlockPos pos) {
            return pos.relative(getConnectedDirection(state));
        }

        @Override
        public boolean dropsItself(BlockState state) {
            return state.getValue(PART) == BedPart.HEAD;
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** A thin decorated tile for any face. */
    public static class Tile extends Block implements Coverable {
        public static final DirectionProperty FACING = BlockStateProperties.FACING;

        public Tile(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(FACING, Direction.UP));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, FACING);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(FACING);
        }

        @Override
        public boolean takesCover() {
            return false;
        }

        @Override
        public int designs() {
            return 13;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return TILES[state.getValue(FACING).ordinal()];
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getClickedFace());
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : super.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** Storage only its owner can open while locked. */
    public static class Safe extends Block implements Coverable {
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;

        public Safe(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(FACING, Direction.NORTH));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, FACING);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            SafeEntity safe = (SafeEntity) entity;
            Cover.say(player, "automation" + safe.nextAutomation());
            return state;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new SafeEntity(pos, state);
        }

        @Override
        public boolean mayChange(Player player, CoverEntity entity) {
            return ((SafeEntity) entity).allows(player);
        }

        private static InteractionResult open(Level level, BlockPos pos, Player player) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof SafeEntity safe) {
                if (!safe.allows(player)) {
                    Cover.say(player, "locked");
                    level.playSound(null, pos, SoundEvents.CHEST_LOCKED, SoundSource.BLOCKS, 1, 1);
                } else if (player.isShiftKeyDown() && safe.owns(player)) {
                    Cover.say(player, safe.toggleLock() ? "lock" : "unlock");
                } else {
                    player.openMenu(safe);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            if (level.getBlockEntity(pos) instanceof SafeEntity safe && placer instanceof Player player) {
                safe.setOwner(player);
            }
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
        }

        /** Nobody else can mine a locked safe. */
        @Override
        public float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof SafeEntity safe && !safe.allows(player) ? 0 : super.getDestroyProgress(state, player, level, pos);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof SafeEntity safe) {
                Containers.dropContents(level, pos, safe.items());
                level.updateNeighbourForOutputSignal(pos, this);
            }
            super.onRemove(state, level, pos, next, moving);
        }

        @Override
        public boolean hasAnalogOutputSignal(BlockState state) {
            return true;
        }

        @Override
        public int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            return level.getBlockEntity(pos) instanceof SafeEntity safe ? AbstractContainerMenu.getRedstoneSignalFromContainer(safe.items()) : 0;
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            InteractionResult done = Cover.use(state, level, pos, player, hand, hit);
            return done != InteractionResult.PASS ? done : open(level, pos, player);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }
}
