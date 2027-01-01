package com.framewright;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SimpleWaterloggedBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A piece of a bridge. Its deck is level with the ground beside it, and it needs nothing below. Railings stand in the
 * space above, on every side where one could fall, so they come and go as the bridge grows. {@link BridgeParts} has the
 * steps, the roof and the supports that go with it.
 */
public class Bridge extends Basic.Turned implements SimpleWaterloggedBlock {
    /** Planks, rope, stone, modern; then the same four without railings. */
    public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 7);
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    /** Goes on at the front and back, with railings left and right. */
    public static final int IN_HAND = 0b0101_1010;
    static final int LONGEST = 64;
    /** A roof is this far above the piece it covers. */
    static final int ROOF = 3;
    private static final VoxelShape DECK = Block.box(0, 13, 0, 16, 16, 16);
    private static final Map<Integer, VoxelShape> SHAPES = new ConcurrentHashMap<>();

    public Bridge(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(WATERLOGGED, false));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(STYLE, WATERLOGGED);
    }

    // ---- where railings are needed

    /** Whether it is a piece that one walks on. */
    static boolean bridge(BlockState state) {
        return state.getBlock() instanceof Bridge && !(state.getBlock() instanceof BridgeParts.Roof) && !(state.getBlock() instanceof BridgeParts.Support);
    }

    static double top(BlockGetter level, BlockPos pos) {
        if (level.getBlockState(pos).getBlock() instanceof BridgeParts.Support) {
            return 0; // the legs of some other bridge
        }
        if (level.getBlockState(pos).getBlock() instanceof Railing) {
            return 0;
        }
        VoxelShape shape = level.getBlockState(pos).getCollisionShape(level, pos);
        return shape.isEmpty() ? 0 : shape.max(Direction.Axis.Y);
    }

    /** Whether one can walk on there. At the ends of a bridge a step up or down will do. */
    private static boolean open(BlockGetter level, BlockPos pos, boolean end) {
        if (top(level, pos) >= 0.5 || bridge(level.getBlockState(pos.above())) || bridge(level.getBlockState(pos.below()))) {
            return true;
        }
        double above = top(level, pos.above());
        return end ? above > 0 || level.getFluidState(pos).isEmpty() && top(level, pos.below()) >= 0.5 : above >= 1;
    }

    /** A ladder that one gets off there. */
    static boolean ladder(BlockGetter level, BlockPos pos, Direction way) {
        BlockState state = level.getBlockState(pos);
        return state.getBlock() instanceof Docks.DockLadder && state.getValue(FACING) == way;
    }

    /** One bit for each side with a railing, from the front on clockwise, then one for each side where the bridge goes on. */
    @Override
    public int around(BlockGetter level, BlockPos pos, BlockState state) {
        int out = 0;
        Direction way = state.getValue(FACING);
        for (int i = 0; i < 4; i++) {
            BlockPos beside = pos.relative(way);
            if (bridge(level.getBlockState(beside))) {
                out |= 16 << i;
            } else if (state.getValue(STYLE) < 4 && !open(level, beside, i % 2 == 0) && !ladder(level, beside, way)) {
                out |= 1 << i;
            }
            way = way.getClockWise();
        }
        return out | posts(level, pos, state);
    }

    /** One bit from 256 on for each side where a post of the roof stands. */
    static int posts(BlockGetter level, BlockPos pos, BlockState state) {
        int posts = BridgeParts.Roof.posts(level, pos.above(ROOF));
        int out = 0;
        for (int i = 0; i < 4 && posts != 0; i++) {
            out |= (posts >> (state.getValue(FACING).get2DDataValue() + i & 3) & 1) << 8 + i;
        }
        return out;
    }

    static boolean rail(int place, int side) {
        return (place >> (side & 3) & 1) == 1;
    }

    private static boolean next(int place, int side) {
        return (place >> 4 + (side & 3) & 1) == 1;
    }

    // ---- form

    /** Turns a part that was made for the front to another side. */
    static Box turn(int side, double x0, double y0, double z0, double x1, double y1, double z1, int tex) {
        return switch (side) {
            case 1 -> new Box(16 - z1, y0, x0, 16 - z0, y1, x1, tex);
            case 2 -> new Box(16 - x1, y0, 16 - z1, 16 - x0, y1, 16 - z0, tex);
            case 3 -> new Box(z0, y0, 16 - x1, z1, y1, 16 - x0, tex);
            default -> new Box(x0, y0, z0, x1, y1, z1, tex);
        };
    }

    @Override
    public List<Box> boxes(BlockState state, int place) {
        List<Box> out = new ArrayList<>();
        int style = state.getValue(STYLE) % 4;
        switch (style) {
            case 0 -> {
                for (int z = 0; z < 16; z += 4) {
                    out.add(new Box(0, 14, z + 0.25, 16, 16, z + 3.75));
                }
                out.add(new Box(2, 12, 0, 4, 14, 16));
                out.add(new Box(12, 12, 0, 14, 14, 16));
            }
            case 1 -> {
                for (int z = 0; z < 16; z += 4) {
                    out.add(new Box(0, 15, z + 0.5, 16, 16, z + 3.5));
                }
                out.add(new Box(3, 14, 0, 4, 15, 16, WAX));
                out.add(new Box(12, 14, 0, 13, 15, 16, WAX));
            }
            case 2 -> out.add(new Box(0, 12, 0, 16, 16, 16));
            default -> {
                out.add(new Box(0, 14, 0, 16, 16, 16));
                out.add(new Box(5, 12.5, 0, 11, 14, 16, IRON));
            }
        }
        for (int side = 0; side < 4; side++) {
            if (rail(place, side)) {
                railing(out, style, side, next(place, side + 3), next(place, side + 1));
            }
            // the post at the right end of this side is also the one at the left end of the next
            if (rail(place, side) && !next(place, side + 1) || rail(place, side + 1) && !next(place, side)) {
                post(out, style, side);
            }
            if ((place >> 8 + side & 1) == 1) {
                out.add(turn(side, 6.5, 16, 0, 9.5, 32, 3, style == 3 ? IRON : FRAME));
            }
        }
        return out;
    }

    /** How it looks as an item. */
    public int inHand() {
        return IN_HAND;
    }

    static void post(List<Box> out, int style, int side) {
        switch (style) {
            case 0 -> out.add(turn(side, 13.5, 16, 0, 16, 31, 2.5, FRAME));
            case 1 -> out.add(turn(side, 13.5, 16, 0, 16, 30, 2.5, FRAME));
            case 2 -> {
                out.add(turn(side, 12, 16, 0, 16, 29, 4, FRAME));
                out.add(turn(side, 11.5, 29, 0, 16, 31, 4.5, FRAME));
            }
            default -> out.add(turn(side, 14.5, 16, 0, 16, 30, 1.5, IRON));
        }
    }

    /** One side's railing between its posts, made for the front. */
    static void railing(List<Box> out, int style, int side, boolean left, boolean right) {
        double from = left ? 0 : style == 2 ? 4 : style == 3 ? 1.5 : 2.5;
        double to = right ? 16 : style == 2 ? 12 : style == 3 ? 14.5 : 13.5;
        switch (style) {
            case 0 -> {
                out.add(turn(side, 7, 16, 0.25, 9, 27.5, 2.25, FRAME));
                out.add(turn(side, from, 20, 0.75, 7, 22, 1.75, FRAME));
                out.add(turn(side, 9, 20, 0.75, to, 22, 1.75, FRAME));
                out.add(turn(side, from, 27.5, 0, to, 29.5, 2.5, FRAME));
            }
            case 1 -> {
                // the ropes hang down a little in the middle of every piece
                double[] at = {0, 3, 6, 10, 13, 16};
                double[] high = {1.2, 0.5, 0, 0.5, 1.2};
                for (int i = 0; i < 5; i++) {
                    double a = Math.max(at[i], from);
                    double b = Math.min(at[i + 1], to);
                    if (b > a) {
                        out.add(turn(side, a, 26 + high[i], 0.75, b, 27 + high[i], 1.75, WAX));
                        out.add(turn(side, a, 20 + high[i], 0.75, b, 21 + high[i], 1.75, WAX));
                    }
                }
                if (from == 0) {
                    out.add(turn(side, 0, 16, 0.25, 1, 29, 2.25, FRAME));
                }
                if (to == 16) {
                    out.add(turn(side, 15, 16, 0.25, 16, 29, 2.25, FRAME));
                }
            }
            case 2 -> {
                out.add(turn(side, from, 16, 0.5, to, 26, 3.5, FRAME));
                out.add(turn(side, from, 26, 0, to, 28, 4, FRAME));
            }
            default -> {
                out.add(turn(side, from, 16, 0.5, to, 28, 1, GLASS));
                out.add(turn(side, from, 28, 0, to, 29.5, 1.5, IRON));
            }
        }
    }

    // ---- what one walks on and runs into

    /** The deck, with plain walls for railings: no one should get stuck between two boards. */
    private static VoxelShape simple(BlockState state, int place, double high, double deep) {
        int rails = place & 15;
        if (rails == 0) {
            return DECK;
        }
        Direction front = state.getValue(FACING);
        return SHAPES.computeIfAbsent(rails | front.get2DDataValue() << 4 | (int) high << 6 | (int) (deep * 2) << 12, k -> {
            List<Box> walls = new ArrayList<>();
            for (int side = 0; side < 4; side++) {
                if (rail(rails, side)) {
                    walls.add(turn(side, 0, 16, 0, 16, high, deep, FRAME));
                }
            }
            return Shapes.or(DECK, Shaped.join(walls, front, false)).optimize();
        });
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return simple(state, around(level, pos, state), 30, state.getValue(STYLE) % 4 == 2 ? 4 : 2.5);
    }

    /**
     * Animals, monsters and colonists ask without saying who they are when they look for a way, and would take a
     * railing for a wall they have to climb. They get only the deck then, and meet the railing when they walk into it.
     * It is thinner than it looks, or no one would fit on a bridge that is one block wide.
     */
    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return context instanceof EntityCollisionContext who && who.getEntity() != null ? simple(state, around(level, pos, state), 32, 2) : DECK;
    }

    @Override
    public VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
        return DECK;
    }

    @Override
    public boolean isPathfindable(BlockState state, BlockGetter level, BlockPos pos, PathComputationType type) {
        return type == PathComputationType.WATER && state.getValue(WATERLOGGED);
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

    // ---- building

    /** The piece that a new one goes on from: the one behind it, or else any beside it. */
    protected BlockPos like(BlockGetter level, BlockPos pos, Direction look) {
        for (Direction way : new Direction[] {look.getOpposite(), look.getClockWise(), look.getCounterClockWise(), look}) {
            for (int up : new int[] {0, -1, 1}) {
                if (bridge(level.getBlockState(pos.relative(way).above(up)))) {
                    return pos.relative(way).above(up);
                }
            }
        }
        return null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        Direction look = context.getHorizontalDirection();
        BlockState state = defaultBlockState().setValue(FACING, look).setValue(WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
        BlockPos from = like(level, pos, look);
        if (from != null) {
            BlockState like = level.getBlockState(from);
            state = state.setValue(FACING, like.getValue(FACING)).setValue(STYLE, like.getValue(STYLE));
        }
        return state;
    }

    /** A new piece gets the look of the one it goes on from, as long as the builder carries what that takes. */
    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (level.isClientSide || !(placer instanceof Player player)) {
            return;
        }
        paint(this, state, level, pos, player, like(level, pos, player.getDirection()));
    }

    static void paint(Cover.Coverable block, BlockState state, Level level, BlockPos pos, Player player, BlockPos from) {
        CoverEntity entity = Cover.at(level, pos);
        CoverEntity like = from == null ? null : Cover.at(level, from);
        if (entity != null && like != null) {
            StencilItem.paint(block, state, level, pos, player, entity, like, level.getBlockState(from).getValue(Cover.GLOW));
        }
    }

    /** Gives the whole bridge its next look, with its roof and all that holds it up. */
    @Override
    public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
        int old = state.getValue(STYLE);
        int style = (old + 1) % 8;
        Deque<BlockPos> todo = new ArrayDeque<>(List.of(pos));
        Set<BlockPos> seen = new HashSet<>(todo);
        while (!todo.isEmpty()) {
            BlockPos at = todo.poll();
            for (Direction way : Direction.Plane.HORIZONTAL) {
                for (int up = -1; up < 2; up++) {
                    reach(level, at.relative(way).above(up), old, seen, todo);
                }
            }
            for (int up : new int[] {-ROOF, -1, 1, ROOF}) {
                reach(level, at.above(up), old, seen, todo);
            }
        }
        seen.remove(pos); // this one is done by the hammer itself
        for (BlockPos at : seen) {
            level.setBlock(at, level.getBlockState(at).setValue(STYLE, style), Block.UPDATE_ALL);
        }
        Cover.say(player, "bridge" + style);
        return state.setValue(STYLE, style);
    }

    private static void reach(Level level, BlockPos to, int style, Set<BlockPos> seen, Deque<BlockPos> todo) {
        if (seen.size() < 4096 && !seen.contains(to) && level.isLoaded(to)) {
            BlockState there = level.getBlockState(to);
            if (there.getBlock() instanceof Bridge && there.getValue(STYLE) == style) {
                seen.add(to);
                todo.add(to);
            }
        }
    }

    // ---- following a bridge

    /** How high one is when leaving a piece that way, or the lowest number if its railing is in the way. */
    private static int leave(BlockGetter level, BlockPos at, Direction look) {
        BlockState state = level.getBlockState(at);
        if (!(state.getBlock() instanceof BridgeParts.Steps)) {
            return at.getY() + 1;
        }
        Direction up = state.getValue(FACING);
        return up == look ? at.getY() + 1 : up == look.getOpposite() ? at.getY() : Integer.MIN_VALUE;
    }

    /** The next piece of the bridge that way, if it goes on. */
    static BlockPos next(BlockGetter level, BlockPos at, Direction look) {
        int high = leave(level, at, look);
        if (high == Integer.MIN_VALUE) {
            return null;
        }
        BlockPos front = at.relative(look).atY(high);
        BlockState up = level.getBlockState(front);
        if (up.getBlock() instanceof BridgeParts.Steps && up.getValue(FACING) == look) {
            return front;
        }
        BlockState flat = level.getBlockState(front.below());
        return bridge(flat) && (!(flat.getBlock() instanceof BridgeParts.Steps) || flat.getValue(FACING) == look.getOpposite()) ? front.below() : null;
    }

    /** Where one comes out at the end of the bridge: the place one's feet would be. Null if it does not go that way. */
    static BlockPos end(BlockGetter level, BlockPos at, Direction look) {
        for (int i = 0; i < LONGEST; i++) {
            BlockPos next = next(level, at, look);
            if (next == null) {
                int high = leave(level, at, look);
                return high == Integer.MIN_VALUE ? null : at.relative(look).atY(high);
            }
            at = next;
        }
        return null;
    }

    /** What the items of all parts have in common. */
    public abstract static class PartItem extends BlockItem {
        private final int tips;

        protected PartItem(Block block, Properties p, int tips) {
            super(block, p);
            this.tips = tips;
        }

        static BlockPos on(BlockPlaceContext context) {
            return context.getClickedPos().relative(context.getClickedFace().getOpposite());
        }

        /** Puts it there if there is room. */
        protected InteractionResult put(BlockPlaceContext context, BlockPos to, Direction face) {
            Level level = context.getLevel();
            return to != null && level.isInWorldBounds(to) && level.getBlockState(to).canBeReplaced(context)
                ? super.place(BlockPlaceContext.at(context, to, face)) : InteractionResult.FAIL;
        }

        @Override
        public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
            super.appendHoverText(stack, level, lines, flag);
            for (int i = 0; i < tips; i++) {
                lines.add(Component.translatable(getDescriptionId() + ".tip" + i).withStyle(ChatFormatting.GRAY));
            }
        }
    }

    /**
     * Used on a bridge it goes on at the end one looks at; used on the ground at the edge of a gap it starts over the gap;
     * used on water it lies on the water.
     */
    public static class Item extends PartItem {
        public Item(Block block, Properties p, int tips) {
            super(block, p, tips);
        }

        /** The water one looks at, unless something is in front of it. */
        static BlockHitResult water(Level level, Player player) {
            if (player == null || player.isEyeInFluidType(net.minecraftforge.common.ForgeMod.WATER_TYPE.get())) {
                return null;
            }
            BlockHitResult hit = getPlayerPOVHitResult(level, player, ClipContext.Fluid.SOURCE_ONLY);
            return hit.getType() == HitResult.Type.BLOCK && level.getFluidState(hit.getBlockPos()).getType() == Fluids.WATER
                && level.getBlockState(hit.getBlockPos()).canBeReplaced() ? hit : null;
        }

        @Override
        public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
            BlockHitResult hit = water(level, player);
            return hit == null ? super.use(level, player, hand)
                : new InteractionResultHolder<>(super.useOn(new UseOnContext(player, hand, hit)), player.getItemInHand(hand));
        }

        @Override
        public InteractionResult useOn(UseOnContext context) {
            BlockHitResult hit = water(context.getLevel(), context.getPlayer()); // the click itself went through to the ground below
            return super.useOn(hit == null ? context : new UseOnContext(context.getPlayer(), context.getHand(), hit));
        }

        @Override
        public InteractionResult place(BlockPlaceContext context) {
            Level level = context.getLevel();
            if (context.isSecondaryUseActive() || context.replacingClickedOnBlock()) {
                return super.place(context);
            }
            Direction look = context.getHorizontalDirection();
            BlockPos on = on(context);
            if (bridge(level.getBlockState(on))) {
                BlockPos end = end(level, on, look);
                return put(context, end == null ? null : end.below(), look);
            }
            return context.getClickedFace() == Direction.UP && level.getBlockState(on.relative(look)).canBeReplaced(context)
                ? put(context, on.relative(look), look) : super.place(context);
        }
    }
}
