package com.framewright;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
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
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * A bridge that folds up. Its front points away from the hinge. The pieces really move: lying down they go on from the
 * hinge to the front, raised they stand on top of it, so the way is closed and the gap is open.
 */
public class Drawbridge extends Basic.Turned implements SimpleWaterloggedBlock {
    public static final BooleanProperty UP = BlockStateProperties.UP;
    public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
    public static final BooleanProperty WATERLOGGED = BlockStateProperties.WATERLOGGED;
    public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);
    static final int LONGEST = 16;
    private static final int LIMIT = 512;
    private static final int LEFT = 1;
    private static final int RIGHT = 2;
    private static final int ON = 4;
    private static final int BACK = 8;
    private static final VoxelShape DECK = Block.box(0, 13, 0, 16, 16, 16);
    /** While pieces move they must not answer each other. Only the server thread moves any. */
    private static boolean moving;

    public Drawbridge(Properties p) {
        super(p);
        registerDefaultState(defaultBlockState().setValue(UP, false).setValue(POWERED, false).setValue(WATERLOGGED, false).setValue(STYLE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(UP, POWERED, WATERLOGGED, STYLE);
    }

    // ---- which pieces belong together

    private static Direction out(BlockState state) {
        return state.getValue(UP) ? Direction.UP : state.getValue(FACING);
    }

    private static boolean same(BlockState state, BlockState other) {
        return other.is(state.getBlock()) && other.getValue(FACING) == state.getValue(FACING) && other.getValue(UP) == state.getValue(UP);
    }

    /** The piece at the hinge in the same row. */
    static BlockPos hinge(BlockGetter level, BlockPos pos, BlockState state) {
        Direction back = out(state).getOpposite();
        BlockPos at = pos;
        for (int i = 0; i < LIMIT && same(state, level.getBlockState(at.relative(back))); i++) {
            at = at.relative(back);
        }
        return at;
    }

    /** How many pieces there are from the hinge on. */
    static int length(BlockGetter level, BlockPos hinge, BlockState state) {
        int n = 0;
        while (n < LIMIT && same(state, level.getBlockState(hinge.relative(out(state), n)))) {
            n++;
        }
        return n;
    }

    private static Set<BlockPos> parts(Level level, BlockPos pos, BlockState state) {
        Direction side = state.getValue(FACING).getClockWise();
        Direction[] ways = {out(state), out(state).getOpposite(), side, side.getOpposite()};
        Set<BlockPos> found = new LinkedHashSet<>(List.of(pos));
        Deque<BlockPos> todo = new ArrayDeque<>(found);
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

    // ---- moving

    private record Piece(BlockPos from, BlockPos to, BlockState state, CompoundTag data) {
    }

    /** Folds all of it up or down, if there is room. */
    boolean move(Level level, BlockPos pos, BlockState state, boolean up) {
        if (state.getValue(UP) == up) {
            return true;
        }
        Set<BlockPos> parts = parts(level, pos, state);
        List<Piece> pieces = new ArrayList<>();
        for (BlockPos part : parts) {
            BlockPos hinge = hinge(level, part, state);
            int far = part.distManhattan(hinge);
            BlockPos to = up ? hinge.above(far) : hinge.relative(state.getValue(FACING), far);
            if (!parts.contains(to) && (!level.isInWorldBounds(to) || !level.isLoaded(to) || !level.getBlockState(to).canBeReplaced())) {
                return false;
            }
            CoverEntity entity = Cover.at(level, part);
            pieces.add(new Piece(part, to, level.getBlockState(part), entity == null ? null : entity.saveWithoutMetadata()));
        }
        int quiet = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE | Block.UPDATE_SUPPRESS_DROPS;
        moving = true;
        try {
            for (Piece p : pieces) {
                if (!p.from.equals(p.to)) {
                    level.setBlock(p.from, p.state.getFluidState().createLegacyBlock(), quiet);
                }
            }
            for (Piece p : pieces) {
                boolean wet = p.from.equals(p.to) ? p.state.getValue(WATERLOGGED) : level.getFluidState(p.to).getType() == Fluids.WATER;
                if (!p.from.equals(p.to) && !level.getBlockState(p.to).isAir() && level.getBlockState(p.to).getFluidState().isEmpty()) {
                    level.destroyBlock(p.to, true); // grass and the like
                }
                level.setBlock(p.to, p.state.setValue(UP, up).setValue(WATERLOGGED, wet), quiet);
                CoverEntity entity = Cover.at(level, p.to);
                if (entity != null && p.data != null && !p.from.equals(p.to)) {
                    entity.load(p.data);
                    entity.setChanged();
                    level.sendBlockUpdated(p.to, entity.getBlockState(), entity.getBlockState(), Block.UPDATE_ALL);
                }
            }
            for (Piece p : pieces) {
                level.updateNeighborsAt(p.from, this);
                level.updateNeighborsAt(p.to, this);
                if (p.state.getValue(WATERLOGGED)) {
                    level.scheduleTick(p.from, Fluids.WATER, Fluids.WATER.getTickDelay(level));
                }
            }
        } finally {
            moving = false;
        }
        level.playSound(null, pos, SoundEvents.CHAIN_BREAK, SoundSource.BLOCKS, 1, 0.6F);
        level.playSound(null, pos, up ? SoundEvents.PISTON_EXTEND : SoundEvents.PISTON_CONTRACT, SoundSource.BLOCKS, 0.6F, 0.6F);
        level.gameEvent(null, up ? GameEvent.BLOCK_CLOSE : GameEvent.BLOCK_OPEN, pos);
        return true;
    }

    @Override
    protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (player.getItemInHand(hand).is(asItem())) {
            return InteractionResult.PASS; // makes it bigger
        }
        if (!level.isClientSide && !move(level, pos, state, !state.getValue(UP))) {
            Cover.say(player, "drawbridge_room");
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Like the gates it opens the way with a signal: it comes down, and goes up when the signal ends. Only the hinge listens, as it stays where it is. */
    @Override
    public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean piston) {
        if (moving || level.isClientSide || block == this || !hinge(level, pos, state).equals(pos)) {
            return;
        }
        Set<BlockPos> parts = parts(level, pos, state);
        boolean powered = false;
        for (BlockPos part : parts) {
            powered |= level.hasNeighborSignal(part) && hinge(level, part, state).equals(part);
        }
        if (powered != state.getValue(POWERED)) {
            for (BlockPos part : parts) {
                level.setBlock(part, level.getBlockState(part).setValue(POWERED, powered), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
            }
            move(level, pos, level.getBlockState(pos), !powered);
        }
    }

    // ---- form

    @Override
    public int around(BlockGetter level, BlockPos pos, BlockState state) {
        Direction front = state.getValue(FACING);
        return (same(state, level.getBlockState(pos.relative(front.getCounterClockWise()))) ? LEFT : 0) | (same(state, level.getBlockState(pos.relative(front.getClockWise()))) ? RIGHT : 0)
            | (same(state, level.getBlockState(pos.relative(out(state)))) ? ON : 0) | (same(state, level.getBlockState(pos.relative(out(state).getOpposite()))) ? BACK : 0);
    }

    @Override
    public List<Box> boxes(BlockState state, int place) {
        List<Box> flat = new ArrayList<>();
        int style = state.getValue(STYLE);
        switch (style) {
            case 0 -> {
                for (int z = 0; z < 16; z += 4) {
                    flat.add(new Box(0, 13.5, z + 0.2, 16, 16, z + 3.8));
                }
                for (double x : new double[] {2.5, 11.5}) {
                    flat.add(new Box(x, 12, 0, x + 2, 13.5, 16));
                    for (int z = 0; z < 16; z += 4) { // bolts
                        flat.add(new Box(x + 0.5, 16, z + 1.5, x + 1.5, 16.3, z + 2.5, IRON));
                    }
                }
            }
            case 1 -> {
                for (int x = 0; x < 16; x += 4) {
                    flat.add(new Box(x + 0.2, 13.5, 0, x + 3.8, 16, 16));
                }
                for (int z = 2; z < 16; z += 8) {
                    flat.add(new Box(0, 12, z, 16, 13.5, z + 3));
                    for (int x = 0; x < 16; x += 4) {
                        flat.add(new Box(x + 1.5, 16, z + 1, x + 2.5, 16.3, z + 2, IRON));
                    }
                }
            }
            case 2 -> flat.add(new Box(0, 13, 0, 16, 16, 16));
            default -> {
                flat.add(new Box(0, 14.5, 0, 16, 15.5, 16, LATTICE));
                flat.add(new Box(7, 13, 0, 9, 14.5, 16));
            }
        }
        if (style > 1) { // an iron rim around all of it
            double low = style == 2 ? 12.5 : 13.5;
            if ((place & LEFT) == 0) {
                flat.add(new Box(0, low, 0, 1.5, 16, 16, IRON));
            }
            if ((place & RIGHT) == 0) {
                flat.add(new Box(14.5, low, 0, 16, 16, 16, IRON));
            }
            if ((place & BACK) == 0) {
                flat.add(new Box(0, low, 14.5, 16, 16, 16, IRON));
            }
        }
        if ((place & ON) == 0) {
            flat.add(new Box(0, 12, 0, 16, style > 1 ? 16 : 13.5, 1.5, IRON));
        }
        if ((place & BACK) == 0) { // the hinge
            flat.add(new Box(0, 10.5, 13.5, 16, 12.5, 15.5, IRON));
        }
        if (!state.getValue(UP)) {
            return flat;
        }
        List<Box> out = new ArrayList<>();
        for (Box b : flat) {
            out.add(new Box(b.x0(), 16 - b.z1(), b.y0(), b.x1(), 16 - b.z0(), b.y1(), b.tex()));
        }
        return out;
    }

    /** Raised, its last piece is as high as a fence, or one could jump over a short bridge. */
    private static VoxelShape solid(BlockState state, double high) {
        return state.getValue(UP) ? Shaped.join(List.of(new Box(0, 0, 13, 16, high, 16)), state.getValue(FACING), false) : DECK;
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return solid(state, 16);
    }

    @Override
    public VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return solid(state, same(state, level.getBlockState(pos.above())) ? 16 : 24);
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

    private BlockPos like(BlockGetter level, BlockPos pos) {
        for (Direction way : Direction.values()) {
            if (level.getBlockState(pos.relative(way)).is(this)) {
                return pos.relative(way);
            }
        }
        return null;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Level level = context.getLevel();
        BlockPos pos = context.getClickedPos();
        BlockPos from = like(level, pos);
        BlockState state = from == null ? defaultBlockState().setValue(FACING, context.getHorizontalDirection()).setValue(POWERED, level.hasNeighborSignal(pos))
            : level.getBlockState(from).setValue(Cover.GLOW, false);
        return state.setValue(WATERLOGGED, level.getFluidState(pos).getType() == Fluids.WATER);
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (!level.isClientSide && placer instanceof Player player) {
            Bridge.paint(this, state, level, pos, player, like(level, pos));
        }
    }

    @Override
    public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
        int style = (state.getValue(STYLE) + 1) % 4;
        for (BlockPos part : parts(level, pos, state)) {
            level.setBlock(part, level.getBlockState(part).setValue(STYLE, style), Block.UPDATE_ALL);
        }
        Cover.say(player, "drawbridge" + style);
        return level.getBlockState(pos);
    }

    /** Starts over a gap like a bridge. Used on itself it gets longer, or wider when one looks to the side. */
    public static class Item extends Bridge.PartItem {
        public Item(Block block, Properties p) {
            super(block, p, 4);
        }

        @Override
        public InteractionResult place(BlockPlaceContext context) {
            Level level = context.getLevel();
            if (context.isSecondaryUseActive() || context.replacingClickedOnBlock()) {
                return super.place(context);
            }
            Direction look = context.getHorizontalDirection();
            BlockPos on = on(context);
            BlockState state = level.getBlockState(on);
            if (!(state.getBlock() instanceof Drawbridge)) {
                return context.getClickedFace() == Direction.UP && level.getBlockState(on.relative(look)).canBeReplaced(context)
                    ? put(context, on.relative(look), look) : super.place(context);
            }
            BlockPos hinge = hinge(level, on, state);
            int longest = length(level, hinge, state);
            if (look.getAxis() == state.getValue(FACING).getAxis()) {
                return longest < LONGEST ? put(context, hinge.relative(out(state), longest), look) : InteractionResult.FAIL;
            }
            for (int i = 0; i < LONGEST; i++) {
                hinge = hinge.relative(look);
                int there = length(level, hinge, state);
                if (there < longest) {
                    return put(context, hinge.relative(out(state), there), look);
                }
            }
            return InteractionResult.FAIL;
        }
    }
}
