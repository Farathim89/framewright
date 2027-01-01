package com.framewright;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.StairBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Half;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The railings of a bridge for everything else. Stands along one to four edges of its block, and slants above stairs. */
public class Railing extends Basic {
    /** Planks, rope, stone, modern. */
    public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);
    private static final Direction[] WAYS = {Direction.NORTH, Direction.EAST, Direction.SOUTH, Direction.WEST};
    private static final Box NONE = new Box(6.5, 0, 6.5, 9.5, 14, 9.5);
    /** Nobody jumps down further than this. */
    private static final int DROP = 4;
    private static final Map<List<Object>, VoxelShape> SOLID = new ConcurrentHashMap<>();

    public Railing(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(side(0), true).setValue(side(1), false).setValue(side(2), false).setValue(side(3), false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STYLE, side(0), side(1), side(2), side(3));
    }

    static BooleanProperty side(int i) {
        return PipeBlock.PROPERTY_BY_DIRECTION.get(WAYS[i & 3]);
    }

    private static int number(Direction way) {
        return way.get2DDataValue() + 2 & 3;
    }

    static int count(BlockState state) {
        int n = 0;
        for (int i = 0; i < 4; i++) {
            n += state.getValue(side(i)) ? 1 : 0;
        }
        return n;
    }

    private static boolean has(BlockState state, Direction side) {
        return state.getBlock() instanceof Railing && state.getValue(side(number(side)));
    }

    /** The way up of the stairs below, or null where it is flat. */
    private static Direction slope(BlockGetter level, BlockPos pos) {
        return up(level.getBlockState(pos.below()));
    }

    private static Direction up(BlockState state) {
        if (state.getBlock() instanceof StairBlock && state.getValue(StairBlock.HALF) == Half.BOTTOM) {
            return state.getValue(StairBlock.FACING);
        }
        return state.getBlock() instanceof BridgeParts.Steps ? state.getValue(BridgeParts.Steps.FACING) : null;
    }

    /** Whether the railing at that side goes on that way. */
    private static boolean goesOn(BlockGetter level, BlockPos pos, Direction side, Direction way, Direction slope) {
        BlockPos next = pos.relative(way);
        if (slope == way.getOpposite()) { // the low end
            Direction other = slope(level, next.below());
            return has(level.getBlockState(next.below()), side) && (other == null || other == slope);
        }
        if (has(level.getBlockState(next), side) && slope(level, next) != way) {
            return slope == null || slope(level, next) == null;
        }
        return has(level.getBlockState(next.above()), side) && slope(level, next.above()) == way;
    }

    /** One bit for each side that goes on to the left, then to the right, then the way up plus one. */
    @Override
    public int around(BlockGetter level, BlockPos pos, BlockState state) {
        Direction slope = slope(level, pos);
        int out = slope == null ? 0 : number(slope) + 1 << 8;
        for (int i = 0; i < 4; i++) {
            if (state.getValue(side(i))) {
                out |= goesOn(level, pos, WAYS[i], WAYS[i + 3 & 3], slope) ? 1 << i : 0;
                out |= goesOn(level, pos, WAYS[i], WAYS[i + 1 & 3], slope) ? 16 << i : 0;
            }
        }
        return out;
    }

    private static boolean slants(int place, int side) {
        int slope = place >> 8;
        return slope > 0 && (side - (slope - 1) & 1) == 1;
    }

    @Override
    public List<Box> boxes(BlockState state, int place) {
        List<Box> flat = new ArrayList<>();
        List<Box> out = new ArrayList<>();
        int style = state.getValue(STYLE);
        if (count(state) == 0) { // only commands make this
            return List.of(NONE);
        }
        for (int i = 0; i < 4; i++) {
            int next = i + 1 & 3;
            boolean here = state.getValue(side(i)) && !slants(place, i);
            if (here) {
                Bridge.railing(flat, style, i, (place >> i & 1) == 1, (place >> 4 + i & 1) == 1);
            }
            if (here && (place >> 4 + i & 1) == 0 || state.getValue(side(next)) && !slants(place, next) && (place >> next & 1) == 0) {
                Bridge.post(flat, style, i);
            }
        }
        // a bridge has its railings in the space above it
        flat.forEach(b -> out.add(new Box(b.x0(), b.y0() - 16, b.z0(), b.x1(), b.y1() - 16, b.z1(), b.tex(), true)));
        for (int i = 0; i < 4; i++) {
            if (state.getValue(side(i)) && slants(place, i)) {
                int up = (place >> 8) - 1;
                boolean right = (i - up & 3) == 1;
                List<Box> made = new ArrayList<>();
                BridgeParts.Steps.handrail(made, style, right);
                double deep = style == 2 ? 4 : style == 3 ? 1.5 : 2.5;
                double thick = style == 3 ? 1.5 : 2.5;
                int tex = style == 3 ? IRON : FRAME;
                // seen along the way up, the high end of a railing at the right is its left end
                if ((place >> (right ? i : 4 + i) & 1) == 0) {
                    BridgeParts.Steps.rail(made, right, 0, 12, 0, deep, 31, thick, tex, true);
                }
                if ((place >> (right ? 4 + i : i) & 1) == 0) {
                    BridgeParts.Steps.rail(made, right, 0, 0, 16 - thick, deep, 17, 16, tex, true);
                }
                for (Box b : made) {
                    Box t = Bridge.turn(up, b.x0(), b.y0() - 16, b.z0(), b.x1(), b.y1() - 16, b.z1(), b.tex());
                    out.add(new Box(t.x0(), t.y0(), t.z0(), t.x1(), t.y1(), t.z1(), t.tex(), b.fixed()));
                }
            }
        }
        return out;
    }

    /** How far a point is from the high end. */
    @Override
    public Vec3 moved(BlockState state, int place, Vec3 p) {
        double far = switch ((place >> 8) - 1) {
            case 1 -> 16 - p.x;
            case 2 -> 16 - p.z;
            case 3 -> p.x;
            default -> p.z;
        };
        return p.add(0, 8 - far, 0);
    }

    private VoxelShape solid(BlockState state, int place, double high, double deep) {
        return SOLID.computeIfAbsent(List.of(state, place >> 8, high, deep), k -> {
            List<Box> out = new ArrayList<>(count(state) == 0 ? List.of(NONE) : List.of());
            for (int i = 0; i < 4; i++) {
                if (!state.getValue(side(i))) {
                    continue;
                }
                if (slants(place, i)) {
                    int up = (place >> 8) - 1;
                    boolean right = (i - up & 3) == 1;
                    for (int n = 0; n < 4; n++) {
                        double top = 4 * n - 12;
                        out.add(Bridge.turn(up, right ? 16 - deep : 0, top, 12 - 4 * n, right ? 16 : deep, top + high, 16 - 4 * n, FRAME));
                    }
                } else {
                    out.add(Bridge.turn(i, 0, 0, 0, 16, high, deep, FRAME));
                }
            }
            return Shaped.join(out, Direction.NORTH, false);
        });
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return solid(state, around(level, pos, state), 14, state.getValue(STYLE) == 2 ? 4 : 2.5);
    }

    /**
     * Whether those who look for a way may use this block. They cannot tell at which edge the railing is, so they may when it
     * is at a drop, where none would go anyway. Stairs are always open, or none would use stairs that have a railing.
     */
    private static boolean walkway(BlockGetter level, BlockPos pos, BlockState state) {
        if (slope(level, pos) != null) {
            return true;
        }
        for (int i = 0; i < 4; i++) {
            if (state.getValue(side(i))) {
                BlockPos beside = pos.relative(WAYS[i]);
                for (int down = 0; down <= DROP; down++) {
                    BlockState there = level.getBlockState(beside.below(down));
                    if (!there.getFluidState().isEmpty() || !(there.getBlock() instanceof Railing) && !there.getCollisionShape(level, beside.below(down)).isEmpty()) {
                        return false;
                    }
                }
            }
        }
        return true;
    }

    /** As high as a fence. */
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int place = around(level, pos, state);
        boolean unknown = !(context instanceof EntityCollisionContext who) || who.getEntity() == null;
        return unknown && walkway(level, pos, state) ? Shapes.empty() : solid(state, place, 24, 2);
    }

    /** Without asking the neighbours, see the supports of bridges. */
    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return solid(state, around(level, pos, state), 16, 2);
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return type == PathComputationType.LAND && walkway(level, pos, state);
    }

    @Override
    public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
        List<ItemStack> out = super.getDrops(state, params);
        if (!out.isEmpty()) {
            out.get(0).setCount(Math.max(1, count(state)));
        }
        return out;
    }

    private static BlockState turned(BlockState state, java.util.function.UnaryOperator<Direction> how) {
        BlockState out = state;
        for (int i = 0; i < 4; i++) {
            out = out.setValue(side(number(how.apply(WAYS[i]))), state.getValue(side(i)));
        }
        return out;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return turned(state, rotation::rotate);
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        return turned(state, mirror::mirror);
    }

    /** Any railing next to it, also one step up or down. */
    private static BlockPos like(BlockGetter level, BlockPos pos) {
        for (int up : new int[] {0, -1, 1}) {
            for (Direction way : WAYS) {
                if (level.getBlockState(pos.relative(way).above(up)).getBlock() instanceof Railing) {
                    return pos.relative(way).above(up);
                }
            }
        }
        return null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        Direction at = face.getAxis().isHorizontal() ? face : context.getHorizontalDirection();
        BlockState state = defaultBlockState().setValue(side(0), false).setValue(side(number(at)), true);
        BlockPos from = like(context.getLevel(), context.getClickedPos());
        if (from != null) {
            return state.setValue(STYLE, context.getLevel().getBlockState(from).getValue(STYLE));
        }
        BlockState below = context.getLevel().getBlockState(context.getClickedPos().below());
        return Bridge.bridge(below) ? state.setValue(STYLE, below.getValue(Bridge.STYLE) % 4) : state;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player player) {
            Bridge.paint(this, state, level, pos, player, like(level, pos));
        }
    }

    /** Gives all of it the next look. */
    @Override
    public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
        int old = state.getValue(STYLE);
        int style = (old + 1) % 4;
        Deque<BlockPos> todo = new ArrayDeque<>(List.of(pos));
        Set<BlockPos> seen = new HashSet<>(todo);
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            for (BlockPos near : BlockPos.betweenClosed(at.offset(-1, -1, -1), at.offset(1, 1, 1))) {
                if (seen.size() < 2048 && !seen.contains(near) && level.isLoaded(near)) {
                    BlockState there = level.getBlockState(near);
                    if (there.is(this) && there.getValue(STYLE) == old) {
                        seen.add(near.immutable());
                        todo.add(near.immutable());
                    }
                }
            }
        }
        seen.remove(pos);
        for (BlockPos at : seen) {
            level.setBlock(at, level.getBlockState(at).setValue(STYLE, style), Block.UPDATE_ALL);
        }
        Cover.say(player, "railing" + style);
        return state.setValue(STYLE, style);
    }

    /** Used on the ground it stands at the edge that was clicked; used on a railing it goes on, also up and down stairs. */
    public static class Item extends Bridge.PartItem {
        public Item(Block block, Properties p) {
            super(block, p, 3);
        }

        private static Direction nearest(Vec3 hit, BlockPos pos, Direction look) {
            double x = hit.x - pos.getX() - 0.5;
            double z = hit.z - pos.getZ() - 0.5;
            return Math.max(Math.abs(x), Math.abs(z)) < 0.2 ? look : Direction.getNearest(x, 0, z);
        }

        @Override
        public InteractionResult place(BlockPlaceContext context) {
            Level level = context.getLevel();
            BlockPos on = on(context);
            BlockState state = level.getBlockState(on);
            Direction look = context.getHorizontalDirection();
            Vec3 hit = context.getClickLocation();
            if (context.replacingClickedOnBlock()) {
                return add(context, context.getClickedPos(), nearest(hit, context.getClickedPos(), look));
            }
            if (!(state.getBlock() instanceof Railing)) {
                BlockPos to = context.getClickedPos();
                return add(context, to, nearest(hit, to, look));
            }
            Direction side = nearest(hit, on, look);
            if (!has(state, side)) { // another edge of the same block
                return add(context, on, side);
            }
            Direction way = side.getClockWise();
            double along = look.getAxis() == way.getAxis() ? look.getStepX() * way.getStepX() + look.getStepZ() * way.getStepZ()
                : (hit.x - on.getX() - 0.5) * way.getStepX() + (hit.z - on.getZ() - 0.5) * way.getStepZ();
            way = along < 0 ? way.getOpposite() : way;
            BlockPos at = on;
            for (int i = 0; i < Bridge.LONGEST; i++) {
                BlockPos next = at.relative(way);
                if (slope(level, at) == way.getOpposite()) {
                    next = next.below();
                }
                if (up(level.getBlockState(next)) != null) {
                    next = next.above();
                }
                if (!has(level.getBlockState(next), side)) {
                    return add(context, next, side);
                }
                at = next;
            }
            return InteractionResult.FAIL;
        }

        /** A new piece, or one more edge for a piece that is there. */
        private InteractionResult add(BlockPlaceContext context, BlockPos to, Direction side) {
            Level level = context.getLevel();
            BlockState there = level.getBlockState(to);
            if (!(there.getBlock() instanceof Railing)) {
                return put(context, to, side);
            }
            if (has(there, side)) {
                return InteractionResult.FAIL;
            }
            Player player = context.getPlayer();
            if (!level.isClientSide) {
                level.setBlock(to, there.setValue(side(number(side)), true), Block.UPDATE_ALL);
            }
            level.playSound(player, to, there.getSoundType().getPlaceSound(), SoundSource.BLOCKS, 1, 0.8F);
            if (player == null || !player.getAbilities().instabuild) {
                context.getItemInHand().shrink(1);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
