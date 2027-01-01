package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.fml.DistExecutor;

/**
 * Signs with text on both sides. A sign stands or is fixed to a wall; a hanging one hangs from a ceiling or from an arm.
 * The form is given for a sign that looks south, which is rotation 0, and turned from there.
 */
public class Signs extends Basic {
    public static final IntegerProperty ROTATION = BlockStateProperties.ROTATION_16;
    /** Fixed to a wall, or hangs from an arm on one. */
    public static final BooleanProperty ON_WALL = BooleanProperty.create("on_wall");
    /** Normal, large, low. */
    public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
    private static final VoxelShape TURNED = Block.box(3, 0, 3, 13, 16, 13);

    private final boolean hangs;

    public Signs(Properties p, boolean hangs) {
        super(p);
        this.hangs = hangs;
        registerDefaultState(defaultBlockState().setValue(ROTATION, 0).setValue(ON_WALL, false).setValue(STYLE, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(ROTATION, ON_WALL, STYLE);
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new SignEntity(pos, state);
    }

    // ---- form

    /** The part that is written on. The gap is how far behind this block the thing begins that it is fixed to. */
    public Box board(BlockState state, int gap) {
        int style = state.getValue(STYLE);
        boolean wall = state.getValue(ON_WALL);
        if (hangs) {
            return switch (style) {
                case 1 -> new Box(0, 0, 7.25, 16, 12, 8.75);
                case 2 -> new Box(1, 5, 7.25, 15, 10, 8.75);
                default -> new Box(1, 1, 7.25, 15, 10, 8.75);
            };
        }
        if (wall) {
            double[] y = style == 1 ? new double[] {1.5, 14.5} : style == 2 ? new double[] {5.5, 10.5} : new double[] {4, 12};
            return new Box(0, y[0], -gap, 16, y[1], 1.5 - gap);
        }
        return new Box(0, style == 1 ? 3 : style == 2 ? 11 : 8, 7.25, 16, 16, 8.75);
    }

    @Override
    public List<Box> boxes(BlockState state, int gap) {
        List<Box> out = new ArrayList<>();
        Box board = board(state, gap);
        boolean wall = state.getValue(ON_WALL);
        out.add(board);
        if (hangs) {
            if (wall) {
                out.add(new Box(0, 14, 7, 16, 16, 9));
                if (gap > 0) {
                    out.add(new Box(16, 14, 7, 16 + gap, 16, 9));
                }
            }
            for (int x : new int[] {3, 12}) {
                out.add(new Box(x, board.y1(), 7.5, x + 1, wall ? 14 : 16, 8.5, IRON));
            }
        } else if (!wall) {
            out.add(new Box(7.25, 0, 7.25, 8.75, board.y0(), 8.75));
        }
        return out;
    }

    /** Turned around the middle of the block; points in pixels. */
    @Override
    public Vec3 moved(BlockState state, int place, Vec3 point) {
        int turn = state.getValue(ROTATION);
        if (turn == 0) {
            return null;
        }
        double angle = turn * Math.PI / 8;
        double sin = Math.sin(angle);
        double cos = Math.cos(angle);
        double x = point.x - 8;
        double z = point.z - 8;
        return new Vec3(8 + x * cos - z * sin, point.y, 8 + x * sin + z * cos);
    }

    @Override
    public boolean joins() {
        return false;
    }

    /** Where it is held, seen from this block. */
    private Direction support(BlockState state) {
        if (!state.getValue(ON_WALL)) {
            return hangs ? Direction.UP : Direction.DOWN;
        }
        Direction front = Direction.from2DDataValue(state.getValue(ROTATION) / 4);
        return hangs ? front.getCounterClockWise() : front.getOpposite();
    }

    private BlockState onWall(Direction face) {
        Direction front = hangs ? face.getCounterClockWise() : face;
        return defaultBlockState().setValue(ON_WALL, true).setValue(ROTATION, front.get2DDataValue() * 4);
    }

    /** Reaches back to a thin thing like a fence or a lamp post. */
    @Override
    public int around(BlockGetter level, BlockPos pos, BlockState state) {
        if (!state.getValue(ON_WALL)) {
            return 0;
        }
        Direction way = support(state);
        BlockPos at = pos.relative(way);
        BlockState other = level.getBlockState(at);
        if (other.getBlock() instanceof Signs || other.isFaceSturdy(level, at, way.getOpposite())) {
            return 0;
        }
        VoxelShape shape = other.getShape(level, at);
        if (shape.isEmpty()) {
            return 0;
        }
        double gap = way.getAxisDirection() == Direction.AxisDirection.POSITIVE ? shape.min(way.getAxis()) : 1 - shape.max(way.getAxis());
        return Mth.clamp((int) Math.round(gap * 16), 0, 7);
    }

    @Override
    public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        int turn = state.getValue(ROTATION);
        return turn % 4 != 0 ? TURNED : FLAT.computeIfAbsent(state, s -> Shaped.join(boxes(s, 0), Direction.from2DDataValue(turn / 4 + 2 & 3), false));
    }

    private static final java.util.Map<BlockState, VoxelShape> FLAT = new java.util.concurrent.ConcurrentHashMap<>();

    // ---- placing

    private static boolean holds(LevelReader level, BlockPos at) {
        BlockState state = level.getBlockState(at);
        return !state.getCollisionShape(level, at).isEmpty();
    }

    @Override
    public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
        return holds(level, pos.relative(support(state)));
    }

    @Override
    public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
        return side == support(state) && !state.canSurvive(level, pos) ? net.minecraft.world.level.block.Blocks.AIR.defaultBlockState() : state;
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Direction face = context.getClickedFace();
        BlockState free = defaultBlockState().setValue(ROTATION, RotationSegment.convertToSegment(context.getRotation() + 180));
        if (face.getAxis().isHorizontal()) {
            BlockState wall = onWall(face);
            if (wall.canSurvive(context.getLevel(), context.getClickedPos())) {
                return wall;
            }
        }
        return free.canSurvive(context.getLevel(), context.getClickedPos()) ? free : null;
    }

    @Override
    public BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(ROTATION, rotation.rotate(state.getValue(ROTATION), 16));
    }

    @Override
    public BlockState mirror(BlockState state, Mirror mirror) {
        int turn = mirror.mirror(state.getValue(ROTATION), 16);
        // an arm has to stay on its wall, so there the other side becomes the front
        return state.setValue(ROTATION, hangs && state.getValue(ON_WALL) && mirror != Mirror.NONE ? turn + 8 & 15 : turn);
    }

    @Override
    public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
        return state.cycle(STYLE);
    }

    // ---- writing

    /** Whether someone there looks at the back. */
    static boolean back(BlockState state, BlockPos pos, Vec3 eye) {
        double angle = state.getValue(ROTATION) * Math.PI / 8;
        Vec3 to = eye.subtract(Vec3.atCenterOf(pos));
        return !(state.getBlock() instanceof Signs sign && !sign.hangs && state.getValue(ON_WALL)) && to.z * Math.cos(angle) - to.x * Math.sin(angle) < 0;
    }

    @Override
    public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        super.setPlacedBy(level, pos, state, placer, stack);
        if (placer instanceof Player player && level.getBlockEntity(pos) instanceof SignEntity sign && !sign.written()) {
            write(level, sign, player);
        }
    }

    @Override
    protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        if (!(level.getBlockEntity(pos) instanceof SignEntity sign) || !player.mayBuild() || sign.waxed()) {
            return InteractionResult.PASS;
        }
        ItemStack held = player.getItemInHand(hand);
        if (held.is(Items.HONEYCOMB)) {
            if (!level.isClientSide) {
                sign.wax();
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                level.playSound(null, pos, SoundEvents.HONEYCOMB_WAX_ON, SoundSource.BLOCKS, 1, 1);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        if (player.isShiftKeyDown()) {
            return InteractionResult.PASS;
        }
        write(level, sign, player);
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    private static void write(Level level, SignEntity sign, Player player) {
        if (level.isClientSide) {
            boolean back = back(sign.getBlockState(), sign.getBlockPos(), player.getEyePosition());
            DistExecutor.unsafeRunWhenOn(Dist.CLIENT, () -> () -> com.framewright.client.SignScreen.open(sign, back));
        } else {
            sign.letWrite(player);
        }
    }
}
