package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.AirBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.WallBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.WallSide;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Lamps: always on, on at night, or switched by redstone. */
public final class Lights {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    public static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);
    /** The tallest post that is switched as one. */
    private static final int TALL = 64;

    private Lights() {
    }

    public enum Mode implements StringRepresentable {
        ON, NIGHT, REDSTONE;

        @Override
        public String getSerializedName() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        Mode next() {
            return values()[(ordinal() + 1) % 3];
        }
    }

    /** Says what the lamp can do. */
    public static class Item extends BlockItem {
        public Item(Block block, Properties p) {
            super(block, p);
        }

        @Override
        public void appendHoverText(ItemStack stack, Level level, List<Component> lines, TooltipFlag flag) {
            super.appendHoverText(stack, level, lines, flag);
            if (getBlock() instanceof Post post) {
                if (post.further > 0) {
                    lines.add(Component.translatable("item.framewright.street_light.further", post.further).withStyle(ChatFormatting.GOLD));
                }
                for (String tip : new String[] {"tip", "side", "looks"}) {
                    lines.add(Component.translatable("item.framewright.street_light." + tip).withStyle(ChatFormatting.GRAY));
                }
            } else if (getBlock() instanceof Harbour.Buoy) {
                lines.add(Component.translatable("item.framewright.buoy.tip").withStyle(ChatFormatting.GRAY));
            } else if (getBlock() instanceof Hanging) {
                lines.add(Component.translatable("item.framewright.hanging_light.tip").withStyle(ChatFormatting.GRAY));
            }
            if (getBlock() instanceof Lantern || getBlock() instanceof Hanging) {
                lines.add(Component.translatable("item.framewright.street_light.looks").withStyle(ChatFormatting.GRAY));
            }
            lines.add(Component.translatable("item.framewright.light.tip").withStyle(ChatFormatting.GRAY));
            lines.add(Component.translatable("item.framewright.light.dye").withStyle(ChatFormatting.GRAY));
        }

        /** Used on a hanging light, one more makes it longer, wherever it is clicked. */
        @Override
        public InteractionResult place(BlockPlaceContext context) {
            Level level = context.getLevel();
            BlockPos on = context.replacingClickedOnBlock() ? context.getClickedPos() : context.getClickedPos().relative(context.getClickedFace().getOpposite());
            if (!(getBlock() instanceof Hanging) || context.isSecondaryUseActive() || !(level.getBlockState(on).getBlock() instanceof Hanging)) {
                return super.place(context);
            }
            BlockPos end = Hanging.end(level, on).below();
            return level.isInWorldBounds(end) && level.getBlockState(end).canBeReplaced(context)
                ? super.place(BlockPlaceContext.at(context, end, Direction.DOWN)) : InteractionResult.FAIL;
        }
    }

    // ---- parts that several lamps share

    static int glass(BlockState state) {
        return state.getValue(LIT) ? Shaped.LIGHT : Shaped.DARK;
    }

    static Shaped.Box middle(double x, double y, double z, double wide, double tall, int tex) {
        return new Shaped.Box(x - wide / 2, y, z - wide / 2, x + wide / 2, y + tall, z + wide / 2, tex);
    }

    /** Glass between four corner posts, with a floor and a lid. */
    static void cage(List<Shaped.Box> out, double y, double z, double wide, double tall, int glass) {
        double half = wide / 2;
        out.add(middle(8, y, z, wide, 1, Shaped.FRAME));
        out.add(middle(8, y + tall - 1, z, wide, 1, Shaped.FRAME));
        if (glass != NO_GLASS) {
            out.add(middle(8, y + 1, z, wide - 2, tall - 2, glass));
        }
        for (int i = 0; i < 4; i++) {
            out.add(middle((i & 1) == 0 ? 8.5 - half : 7.5 + half, y + 1, i < 2 ? z + 0.5 - half : z - 0.5 + half, 1, tall - 2, Shaped.FRAME));
        }
    }

    /** A ball of glass, 8 across. */
    private static void globe(List<Shaped.Box> out, double y, double z, int glass) {
        out.add(new Shaped.Box(5, y + 1, z - 3, 11, y + 7, z + 3, glass));
        out.add(new Shaped.Box(6, y, z - 2, 10, y + 8, z + 2, glass));
        out.add(new Shaped.Box(4, y + 2, z - 2, 12, y + 6, z + 2, glass));
        out.add(new Shaped.Box(6, y + 2, z - 4, 10, y + 6, z + 4, glass));
    }

    /** A standing sheet of flame, seen from the front or from the side. */
    private static void sheet(List<Shaped.Box> out, double x, double y, double z, double wide, double tall, boolean side, int tex) {
        double a = side ? 0.01 : wide / 2;
        double b = side ? wide / 2 : 0.01;
        out.add(new Shaped.Box(x - a, y, z - b, x + a, y + tall, z + b, tex));
    }

    /** A candle between four thin posts, open at the sides. */
    private static void candle(List<Shaped.Box> out, double y, double z, double wide, double tall, int glass) {
        cage(out, y, z, wide, tall, NO_GLASS);
        out.add(middle(8, y + 1, z, 2.5, tall - 5.5, Shaped.WAX));
        out.add(middle(8, y + tall - 4.5, z, 0.4, 0.5, Shaped.IRON));
        if (glass == Shaped.LIGHT) {
            sheet(out, 8, y + tall - 4, z, 3, 3, false, Shaped.CANDLE);
            sheet(out, 8, y + tall - 4, z, 3, 3, true, Shaped.CANDLE);
        }
    }

    /** Fire in a basket of iron bars, 8 across and 9 high with the flames. */
    private static void basket(List<Shaped.Box> out, double y, double z, int glass) {
        out.add(middle(8, y, z, 6, 1, Shaped.IRON));
        for (int i = 0; i < 9; i++) {
            if (i != 4) {
                out.add(middle(4.5 + i % 3 * 3.5, y + (i % 2 == 0 ? 0.5 : 1), z - 3.5 + i / 3 * 3.5, 0.8, 5, Shaped.IRON));
            }
        }
        for (double side : new double[] {-4, 3.2}) {
            out.add(new Shaped.Box(4, y + 3.6, z + side, 12, y + 4.6, z + side + 0.8));
            out.add(new Shaped.Box(8 + side, y + 3.6, z - 3.2, 8.8 + side, y + 4.6, z + 3.2));
        }
        out.add(middle(8, y + 1, z, 5.5, 1.5, glass == Shaped.LIGHT ? Shaped.EMBERS : Shaped.DARK));
        out.add(middle(8, y + 2.5, z, 3.5, 0.8, glass == Shaped.LIGHT ? Shaped.EMBERS : Shaped.DARK));
        if (glass == Shaped.LIGHT) {
            for (double at : new double[] {-1.3, 1.3}) {
                sheet(out, 8, y + 1.5, z + at, 6.4, 7.5, false, Shaped.FIRE);
                sheet(out, 8 + at, y + 1.5, z, 6.4, 7.5, true, Shaped.FIRE);
            }
        }
    }

    /** A round lantern of paper with thin hoops, 9 across and 8 high. */
    private static void paper(List<Shaped.Box> out, double y, double z, int glass) {
        out.add(middle(8, y, z, 5, 1, Shaped.FRAME));
        out.add(middle(8, y + 1, z, 7, 6, glass));
        out.add(middle(8, y + 2, z, 8.5, 4, glass));
        out.add(middle(8, y + 2.8, z, 9, 0.4, Shaped.FRAME));
        out.add(middle(8, y + 4.8, z, 9, 0.4, Shaped.FRAME));
        out.add(middle(8, y + 7, z, 5, 1, Shaped.FRAME));
    }

    /** A flat square ring of light with a cross that holds it. */
    private static void ring(List<Shaped.Box> out, double y, double z, double wide, int glass) {
        double half = wide / 2;
        for (int i = 0; i < 2; i++) {
            double low = i == 0 ? -half : half - 1.5;
            out.add(new Shaped.Box(8 - half, y, z + low, 8 + half, y + 1.5, z + low + 1.5, glass));
            out.add(new Shaped.Box(8 + low, y, z + 1.5 - half, 9.5 + low, y + 1.5, z + half - 1.5, glass));
        }
        out.add(new Shaped.Box(8 - half, y + 1.5, z - 0.5, 8 + half, y + 2.3, z + 0.5));
        out.add(new Shaped.Box(7.5, y + 1.5, z - half, 8.5, y + 2.3, z - 0.5));
        out.add(new Shaped.Box(7.5, y + 1.5, z + 0.5, 8.5, y + 2.3, z + half));
    }

    /** Classic, modern, globe, candle, fire basket, paper, flat, ring. */
    private static final int LOOKS = 8;
    private static final int NO_GLASS = -1;

    /** The lamp of a street light with its middle at z, and the arm that holds it, which ends at the back. */
    private static void hang(List<Shaped.Box> out, int style, double z, double back, int glass) {
        switch (style) {
            case 1 -> {
                out.add(new Shaped.Box(7, 13, z + 6, 9, 15, back));
                out.add(new Shaped.Box(5.5, 13, z - 5, 10.5, 15, z + 6));
                out.add(new Shaped.Box(6.5, 12, z - 4, 9.5, 13, z + 5, glass));
            }
            case 6 -> {
                out.add(new Shaped.Box(7, 13.5, z + 5, 9, 14.5, back));
                out.add(new Shaped.Box(4, 13.5, z - 5, 12, 14.5, z + 5));
                out.add(new Shaped.Box(5, 13, z - 4, 11, 13.5, z + 4, glass));
            }
            case 7 -> {
                out.add(new Shaped.Box(7, 13.3, z - 1, 9, 14.8, back));
                ring(out, 11, z, 10, glass);
            }
            default -> {
                out.add(new Shaped.Box(7, 13, z - 1, 9, 15, back));
                switch (style) {
                    case 2 -> {
                        out.add(middle(8, 11, z, 4, 2, Shaped.FRAME));
                        globe(out, 3, z, glass);
                    }
                    case 3 -> {
                        out.add(middle(8, 12, z, 1, 1, Shaped.IRON));
                        out.add(middle(8, 11, z, 4, 1, Shaped.FRAME));
                        candle(out, 2, z, 7, 9, glass);
                    }
                    case 4 -> {
                        basket(out, 2, z, glass);
                        out.add(new Shaped.Box(4, 13, z - 0.5, 7, 14, z + 0.5));
                        out.add(new Shaped.Box(9, 13, z - 0.5, 12, 14, z + 0.5));
                        out.add(middle(4.5, 7, z, 0.6, 6, Shaped.IRON));
                        out.add(middle(11.5, 7, z, 0.6, 6, Shaped.IRON));
                    }
                    case 5 -> {
                        out.add(middle(8, 11, z, 1, 2, Shaped.IRON));
                        paper(out, 3, z, glass);
                        out.add(middle(8, 1, z, 1, 2, Shaped.FRAME));
                    }
                    default -> {
                        out.add(middle(8, 12, z, 1, 1, Shaped.IRON));
                        out.add(middle(8, 11, z, 4, 1, Shaped.FRAME));
                        cage(out, 3, z, 6, 8, glass);
                    }
                }
            }
        }
    }

    /** What a fire basket hangs on. */
    private static void bail(List<Shaped.Box> out, double y, double top) {
        out.add(middle(4.5, y, 8, 0.6, top - y, Shaped.IRON));
        out.add(middle(11.5, y, 8, 0.6, top - y, Shaped.IRON));
        out.add(new Shaped.Box(4, top, 7.5, 12, top + 1, 8.5));
    }

    /** Gives a light its next look and tells which one that is. */
    private static BlockState look(BlockState state, IntegerProperty style, Player player, String kind) {
        BlockState next = state.cycle(style);
        if (player != null) {
            Cover.say(player, kind + next.getValue(style));
        }
        return next;
    }

    /** How far something has to reach back into the next space to touch a wall block there, which is thinner than others. */
    private static int gap(BlockGetter level, BlockPos pos, Direction front) {
        BlockState behind = level.getBlockState(pos.relative(front.getOpposite()));
        return behind.getBlock() instanceof WallBlock ? behind.getValue(WallBlock.UP) ? 4 : 5 : 0;
    }

    /** What all lamps can do. */
    public abstract static class Lamp extends Basic {
        protected Lamp(Properties p, Mode mode) {
            super(p.randomTicks());
            registerDefaultState(defaultBlockState().setValue(LIT, mode == Mode.ON).setValue(MODE, mode));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(LIT, MODE);
        }

        @Override
        public boolean joins() {
            return false;
        }

        /** Whether this piece has a bulb at all. */
        protected boolean bulb(BlockState state) {
            return true;
        }

        protected boolean powered(Level level, BlockPos pos, BlockState state) {
            return level.hasNeighborSignal(pos);
        }

        /** How many blocks further than usual it lights. */
        protected int further(BlockGetter level, BlockPos pos, BlockState state) {
            return 0;
        }

        /** Light ends 14 blocks from where it starts, so a strong lamp lets some start in the air on each side of it. */
        private void spread(Level level, BlockPos pos, BlockState state) {
            int far = state.getValue(LIT) ? further(level, pos, state) : 0;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                BlockPos at = pos;
                for (int i = 0; i < far && level.isLoaded(at.relative(side)) && Glow.free(level.getBlockState(at.relative(side))); i++) {
                    at = at.relative(side);
                }
                if (!at.equals(pos) && !(level.getBlockState(at).getBlock() instanceof Glow)) {
                    level.setBlock(at, Framewright.LIGHT_SOURCE.get().defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                }
            }
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            super.onRemove(state, level, pos, next, moving);
            if (!level.isClientSide && state.getValue(LIT)) {
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    for (int i = 1; i <= Glow.FAR; i++) {
                        BlockPos at = pos.relative(side, i);
                        if (level.isLoaded(at) && level.getBlockState(at).getBlock() instanceof Glow glow) {
                            level.scheduleTick(at, glow, 2);
                        }
                    }
                }
            }
        }

        private boolean wanted(Level level, BlockPos pos, BlockState state) {
            return bulb(state) && switch (state.getValue(MODE)) {
                case ON -> true;
                case NIGHT -> !level.isDay();
                case REDSTONE -> powered(level, pos, state);
            };
        }

        final void refresh(Level level, BlockPos pos, BlockState state) {
            boolean wanted = wanted(level, pos, state);
            if (wanted != state.getValue(LIT)) {
                level.setBlock(pos, state.setValue(LIT, wanted), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            }
        }

        final void setMode(Level level, BlockPos pos, BlockState state, Mode mode) {
            BlockState next = state.setValue(MODE, mode);
            level.setBlock(pos, next.setValue(LIT, wanted(level, pos, next)), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
        }

        /** Sets off one look at the sky or the redstone around; at night lamps keep looking by themselves. */
        private void plan(Level level, BlockPos pos, BlockState state) {
            if (!level.isClientSide && (bulb(state) && state.getValue(MODE) == Mode.NIGHT || state.getValue(LIT) && further(level, pos, state) > 0 || wanted(level, pos, state) != state.getValue(LIT))
                    && !level.getBlockTicks().hasScheduledTick(pos, this)) {
                level.scheduleTick(pos, this, wanted(level, pos, state) != state.getValue(LIT) ? 1 : 40 + level.random.nextInt(60));
            }
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            super.onPlace(state, level, pos, old, moving);
            if (!level.isClientSide) {
                spread(level, pos, state);
            }
            plan(level, pos, state);
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            refresh(level, pos, state);
            BlockState now = level.getBlockState(pos);
            if (now.is(this)) {
                spread(level, pos, now);
                plan(level, pos, now);
            }
        }

        /** Gets a lamp going again that was put down by something that skips the usual steps. */
        @Override
        public void randomTick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            plan(level, pos, state);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            super.neighborChanged(state, level, pos, block, from, moving);
            if (!level.isClientSide && state.getValue(MODE) == Mode.REDSTONE) {
                refresh(level, pos, state);
            }
        }

        /** Changes when the lamp is on. Returns the new choice, or null when there is no bulb. */
        protected Mode nextMode(Level level, BlockPos pos, BlockState state) {
            Mode mode = state.getValue(MODE).next();
            setMode(level, pos, state, mode);
            return mode;
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!player.getItemInHand(hand).isEmpty() || hand != InteractionHand.MAIN_HAND || !player.mayBuild()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                Mode mode = nextMode(level, pos, state);
                if (mode != null) {
                    Cover.say(player, "light_" + mode.getSerializedName());
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /**
     * Light without a lamp: nothing to see, touch or click, and anything can be built there. Not air to the game, which
     * would not keep it where a whole section of a chunk is empty. Goes away by itself when no strong lamp needs it.
     */
    public static class Glow extends AirBlock {
        /** As far as the strongest lamp puts it. */
        static final int FAR = 5;

        public Glow(Properties p) {
            super(p);
        }

        @Override
        public void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
            level.scheduleTick(pos, this, 80);
        }

        static boolean free(BlockState state) {
            return state.isAir() || state.getBlock() instanceof Glow;
        }

        private static boolean needed(Level level, BlockPos pos) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                for (int i = 1; i <= FAR; i++) {
                    BlockPos at = pos.relative(side, i);
                    if (!level.isLoaded(at)) {
                        return true; // nobody can tell right now
                    }
                    BlockState state = level.getBlockState(at);
                    if (state.getBlock() instanceof Lamp lamp && state.getValue(LIT) && lamp.further(level, at, state) >= i) {
                        return true;
                    }
                    if (!free(state)) {
                        break;
                    }
                }
            }
            return false;
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (needed(level, pos)) {
                level.scheduleTick(pos, this, 80);
            } else {
                level.setBlock(pos, net.minecraft.world.level.block.Blocks.AIR.defaultBlockState(), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
            }
        }
    }

    /** Stands, hangs, or is held by a wall. */
    public static class Lantern extends Lamp {
        public enum Hold implements StringRepresentable {
            FLOOR, CEILING, WALL;

            @Override
            public String getSerializedName() {
                return name().toLowerCase(java.util.Locale.ROOT);
            }
        }

        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        public static final EnumProperty<Hold> HOLD = EnumProperty.create("hold", Hold.class);
        /** Lantern, big lantern, globe, lampshade, candle, fire basket, paper, modern. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 7);

        public Lantern(Properties p) {
            super(p, Mode.ON);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HOLD, Hold.FLOOR).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING, HOLD, STYLE);
        }

        @Override
        public Direction front(BlockState state) {
            return state.getValue(FACING);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return state.getValue(HOLD) == Hold.WALL ? gap(level, pos, state.getValue(FACING)) : 0;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            Hold hold = state.getValue(HOLD);
            double y = hold == Hold.FLOOR ? 0 : hold == Hold.CEILING ? 4 : 2;
            int glass = glass(state);
            switch (state.getValue(STYLE)) {
                case 1 -> cage(out, y, 8, 8, 10, glass);
                case 2 -> {
                    out.add(middle(8, y, 8, 5, 1, FRAME));
                    globe(out, y + 1, 8, glass);
                    out.add(middle(8, y + 9, 8, 3, 1, FRAME));
                }
                case 3 -> {
                    out.add(middle(8, y, 8, 6, 1, FRAME));
                    out.add(middle(8, y + 1, 8, 1, 4, IRON));
                    out.add(middle(8, y + 5, 8, 6, 4, glass));
                    out.add(new Box(4, y + 4, 4, 12, y + 10, 5));
                    out.add(new Box(4, y + 4, 11, 12, y + 10, 12));
                    out.add(new Box(4, y + 4, 5, 5, y + 10, 11));
                    out.add(new Box(11, y + 4, 5, 12, y + 10, 11));
                    if (hold != Hold.FLOOR) { // what it hangs on
                        out.add(new Box(5, y + 9, 7.5, 11, y + 10, 8.5, IRON));
                    }
                }
                case 4 -> {
                    candle(out, y, 8, 7, 9, glass);
                    out.add(middle(8, y + 9, 8, 4, 1, FRAME));
                }
                case 5 -> {
                    basket(out, y, 8, glass);
                    if (hold != Hold.FLOOR) {
                        bail(out, y + 4.5, y + 9);
                    }
                }
                case 6 -> {
                    paper(out, y, 8, glass);
                    out.add(middle(8, y + 8, 8, 2, 2, FRAME));
                }
                case 7 -> {
                    out.add(middle(8, y, 8, 5, 1, FRAME));
                    out.add(middle(8, y + 1, 8, 4, 8, glass));
                    out.add(middle(8, y + 9, 8, 5, 1, FRAME));
                }
                default -> {
                    cage(out, y, 8, 6, 9, glass);
                    out.add(middle(8, y + 9, 8, 4, 1, FRAME));
                }
            }
            if (hold == Hold.CEILING) {
                out.add(middle(8, 14, 8, 1, 2, IRON));
            } else if (hold == Hold.WALL) {
                out.add(middle(8, 12, 8, 1, 1, IRON));
                out.add(new Box(7, 13, 7, 9, 14, 15));
                out.add(new Box(6, 9, 15, 10, 15, 16));
                if (place > 0) {
                    out.add(new Box(7, 12, 16, 9, 14, 16 + place));
                }
            }
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return look(state, STYLE, player, "lantern");
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction on = context.getClickedFace();
            BlockState state = defaultBlockState().setValue(FACING, on.getAxis().isVertical() ? context.getHorizontalDirection().getOpposite() : on);
            return state.setValue(HOLD, on == Direction.UP ? Hold.FLOOR : on == Direction.DOWN ? Hold.CEILING : Hold.WALL);
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }
    }

    /** A flat light for ceilings, walls and floors. */
    public static class Panel extends Lamp {
        /** Where it shines to. */
        public static final DirectionProperty FACING = BlockStateProperties.FACING;
        public static final BooleanProperty ACROSS = BooleanProperty.create("across");
        /** Whole side, small square, strip, spot. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);

        public Panel(Properties p) {
            super(p, Mode.ON);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP).setValue(ACROSS, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING, ACROSS, STYLE);
        }

        /** From a flat drawing: two ways across, and how far it stands out from the side it lies on. */
        private static Box flat(BlockState state, double a0, double b0, double t0, double a1, double b1, double t1, int tex) {
            boolean swap = state.getValue(ACROSS);
            double p0 = swap ? b0 : a0;
            double p1 = swap ? b1 : a1;
            double q0 = swap ? a0 : b0;
            double q1 = swap ? a1 : b1;
            return switch (state.getValue(FACING)) {
                case UP -> new Box(p0, t0, q0, p1, t1, q1, tex);
                case DOWN -> new Box(p0, 16 - t1, q0, p1, 16 - t0, q1, tex);
                case SOUTH -> new Box(p0, q0, t0, p1, q1, t1, tex);
                case NORTH -> new Box(p0, q0, 16 - t1, p1, q1, 16 - t0, tex);
                case EAST -> new Box(t0, q0, p0, t1, q1, p1, tex);
                case WEST -> new Box(16 - t1, q0, p0, 16 - t0, q1, p1, tex);
            };
        }

        /** A rim with glass in it that lies a little deeper. */
        private static List<Box> rim(BlockState state, double from, double to, double rim, double thick, int glass) {
            return List.of(flat(state, from, from, 0, to, from + rim, thick, FRAME), flat(state, from, to - rim, 0, to, to, thick, FRAME),
                flat(state, from, from + rim, 0, from + rim, to - rim, thick, FRAME), flat(state, to - rim, from + rim, 0, to, to - rim, thick, FRAME),
                flat(state, from + rim, from + rim, 0, to - rim, to - rim, thick - 0.5, glass));
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            int glass = glass(state);
            return switch (state.getValue(STYLE)) {
                case 1 -> rim(state, 3, 13, 1, 2, glass);
                case 2 -> List.of(flat(state, 5, 0, 0, 11, 16, 1, FRAME), flat(state, 6.5, 0, 1, 9.5, 16, 2.5, glass));
                case 3 -> List.of(flat(state, 5, 4, 0, 11, 12, 1, FRAME), flat(state, 4, 5, 0, 5, 11, 1, FRAME), flat(state, 11, 5, 0, 12, 11, 1, FRAME),
                    flat(state, 6, 5, 1, 10, 11, 2, glass), flat(state, 5, 6, 1, 6, 10, 2, glass), flat(state, 10, 6, 1, 11, 10, 2, glass));
                default -> rim(state, 0, 16, 2, 2, glass);
            };
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            if (state.getValue(STYLE) == 2 && !state.getValue(ACROSS)) {
                return state.setValue(ACROSS, true);
            }
            return state.setValue(ACROSS, false).cycle(STYLE);
        }

        /** Takes over style and direction from a light it is put next to. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState().setValue(FACING, context.getClickedFace());
            BlockState on = context.getLevel().getBlockState(context.getClickedPos().relative(context.getClickedFace().getOpposite()));
            if (on.is(this)) {
                return state.setValue(FACING, on.getValue(FACING)).setValue(STYLE, on.getValue(STYLE)).setValue(ACROSS, on.getValue(ACROSS));
            }
            return state;
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            Direction facing = state.getValue(FACING);
            boolean turns = facing.getAxis().isVertical() && (rotation == Rotation.CLOCKWISE_90 || rotation == Rotation.COUNTERCLOCKWISE_90);
            return (turns ? state.cycle(ACROSS) : state).setValue(FACING, rotation.rotate(facing));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }
    }

    /** Hangs from a ceiling. More of them below each other make the cord longer; the lamp is always at the lower end. */
    public static class Hanging extends Lamp {
        /** The lowest piece, which has the lamp. */
        public static final BooleanProperty BOTTOM = BlockStateProperties.BOTTOM;
        /** Shade, lantern, globe, chandelier, candle, fire basket, paper, ring. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 7);

        public Hanging(Properties p) {
            super(p.dynamicShape(), Mode.ON);
            registerDefaultState(defaultBlockState().setValue(BOTTOM, true).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(BOTTOM, STYLE);
        }

        @Override
        protected boolean bulb(BlockState state) {
            return state.getValue(BOTTOM);
        }

        /** 1 when it goes on above. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return level.getBlockState(pos.above()).getBlock() instanceof Hanging ? 1 : 0;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            double low = 0;
            if (bulb(state)) {
                int glass = glass(state);
                switch (style) {
                    case 1 -> {
                        cage(out, 0, 8, 7, 9, glass);
                        out.add(middle(8, 9, 8, 4, 1, FRAME));
                        low = 10;
                    }
                    case 2 -> {
                        globe(out, 0, 8, glass);
                        out.add(middle(8, 8, 8, 3, 1, FRAME));
                        low = 9;
                    }
                    case 3 -> {
                        out.add(new Box(1, 3, 7, 15, 4, 9));
                        out.add(new Box(7, 3, 1, 9, 4, 7));
                        out.add(new Box(7, 3, 9, 9, 4, 15));
                        out.add(middle(8, 4, 8, 3, 2, FRAME));
                        out.add(middle(8, 1, 8, 3, 2, FRAME));
                        for (int i = 0; i < 4; i++) {
                            double x = i == 0 ? 2.5 : i == 1 ? 13.5 : 8;
                            double z = i == 2 ? 2.5 : i == 3 ? 13.5 : 8;
                            out.add(middle(x, 4, z, 3, 1, FRAME));
                            out.add(middle(x, 5, z, 2, 4, glass));
                        }
                        low = 6;
                    }
                    case 4 -> {
                        candle(out, 0, 8, 7, 9, glass);
                        out.add(middle(8, 9, 8, 4, 1, FRAME));
                        low = 10;
                    }
                    case 5 -> {
                        basket(out, 0, 8, glass);
                        bail(out, 4.5, 11);
                        low = 12;
                    }
                    case 6 -> {
                        out.add(middle(8, 0, 8, 1, 2, FRAME));
                        paper(out, 2, 8, glass);
                        low = 10;
                    }
                    case 7 -> {
                        ring(out, 4, 8, 13, glass);
                        low = 6.3;
                    }
                    default -> {
                        out.add(middle(8, 1, 8, 5, 3, glass));
                        out.add(middle(8, 4, 8, 12, 2, FRAME));
                        out.add(middle(8, 6, 8, 8, 2, FRAME));
                        out.add(middle(8, 8, 8, 4, 2, FRAME));
                        low = 10;
                    }
                }
            }
            double top = place == 0 ? 15 : 16;
            out.add(middle(8, low, 8, style == 0 || style == 2 || style > 5 ? 1 : 1.5, top - low, IRON));
            if (place == 0) {
                out.add(middle(8, 15, 8, 6, 1, FRAME));
            }
            return out;
        }

        /** The lowest piece of the cord. */
        static BlockPos end(BlockGetter level, BlockPos pos) {
            BlockPos at = pos;
            for (int i = 0; i < TALL && level.getBlockState(at.below()).getBlock() instanceof Hanging; i++) {
                at = at.below();
            }
            return at;
        }

        /** Every piece, from the lamp up. */
        private static List<BlockPos> cord(BlockGetter level, BlockPos pos) {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos at = end(level, pos); out.size() < TALL && level.getBlockState(at).getBlock() instanceof Hanging; at = at.above()) {
                out.add(at);
            }
            return out;
        }

        @Override
        protected boolean powered(Level level, BlockPos pos, BlockState state) {
            return cord(level, pos).stream().anyMatch(level::hasNeighborSignal);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            BlockPos lamp = end(level, pos);
            BlockState there = level.getBlockState(lamp);
            if (!level.isClientSide && there.getBlock() instanceof Hanging && there.getValue(MODE) == Mode.REDSTONE) {
                refresh(level, lamp, there);
            }
        }

        @Override
        protected Mode nextMode(Level level, BlockPos pos, BlockState state) {
            Mode mode = level.getBlockState(end(level, pos)).getValue(MODE).next();
            for (BlockPos at : cord(level, pos)) {
                setMode(level, at, level.getBlockState(at), mode);
            }
            return mode;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = look(state, STYLE, player, "hanging");
            for (BlockPos at : cord(level, pos)) {
                if (!at.equals(pos)) {
                    level.setBlock(at, level.getBlockState(at).setValue(STYLE, next.getValue(STYLE)), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                }
            }
            return next;
        }

        private static BlockState join(BlockState state, LevelAccessor level, BlockPos pos) {
            boolean more = level.getBlockState(pos.below()).getBlock() instanceof Hanging;
            return more ? state.setValue(BOTTOM, false).setValue(LIT, false) : state.setValue(BOTTOM, true);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState();
            BlockState above = context.getLevel().getBlockState(context.getClickedPos().above());
            if (above.getBlock() instanceof Hanging) {
                state = state.setValue(STYLE, above.getValue(STYLE)).setValue(MODE, above.getValue(MODE)).setValue(LIT, above.getValue(LIT));
            }
            return join(state, context.getLevel(), context.getClickedPos());
        }

        /** When a light is made longer, the colour of its bulb moves down with the lamp. */
        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, net.minecraft.world.entity.LivingEntity who, ItemStack stack) {
            super.setPlacedBy(level, pos, state, who, stack);
            CoverEntity above = level.getBlockState(pos.above()).getBlock() instanceof Hanging ? Cover.at(level, pos.above()) : null;
            CoverEntity here = Cover.at(level, pos);
            if (!level.isClientSide && above != null && here != null && above.look().dye() >= 0 && here.look().dye() < 0) {
                here.setDye(above.look().dye());
                above.setDye(-1);
            }
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return join(state, level, pos);
        }
    }

    /** Lies in the corner where two sides meet: under the ceiling, above the floor, or between two walls. */
    public static class Corner extends Lamp {
        public static final IntegerProperty EDGE = Pieces.Trim.EDGE;
        /** Open strip, strip with closed ends, short light in the middle, and a small one at either end. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 4);

        public Corner(Properties p) {
            super(p, Mode.ON);
            registerDefaultState(defaultBlockState().setValue(EDGE, Pieces.Trim.edge(Direction.UP, Direction.SOUTH)).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(EDGE, STYLE);
        }

        /** A box given by how far it is from each of the two sides, and by its place along the corner. */
        private static Box in(int edge, double a0, double b0, double a1, double b1, double from, double to, int tex) {
            int axis = edge / 4;
            int first = axis == 0 ? 1 : 0;
            int second = axis == 2 ? 1 : 2;
            double[] low = new double[3];
            double[] high = new double[3];
            low[axis] = from;
            high[axis] = to;
            low[first] = (edge & 1) == 1 ? 16 - a1 : a0;
            high[first] = (edge & 1) == 1 ? 16 - a0 : a1;
            low[second] = (edge & 2) == 2 ? 16 - b1 : b0;
            high[second] = (edge & 2) == 2 ? 16 - b0 : b1;
            return new Box(low[0], low[1], low[2], high[0], high[1], high[2], tex);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            int edge = state.getValue(EDGE);
            int style = state.getValue(STYLE);
            int glass = glass(state);
            List<Box> out = new ArrayList<>();
            double from = style == 2 ? 5 : style == 4 ? 10 : 0;
            double to = style == 2 ? 11 : style == 3 ? 6 : 16;
            out.add(in(edge, 0, 0, 5, 1, from, to, FRAME));
            out.add(in(edge, 0, 1, 1, 5, from, to, FRAME));
            if (style == 0) {
                out.add(in(edge, 1, 1, 4, 4, from, to, glass));
                return out;
            }
            out.add(in(edge, 1, 1, 5, 5, from, from + 1, FRAME));
            out.add(in(edge, 1, 1, 5, 5, to - 1, to, FRAME));
            out.add(in(edge, 1, 1, 4.5, 4.5, from + 1, to - 1, glass));
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        /** Takes the corner nearest to the click, and the look of a light it goes on from. */
        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            int edge = Pieces.Trim.edge(context.getClickedFace().getOpposite(), Pieces.Trim.near(context));
            BlockState state = defaultBlockState().setValue(EDGE, edge);
            Direction.Axis along = Direction.Axis.values()[edge / 4];
            for (Direction.AxisDirection way : Direction.AxisDirection.values()) {
                BlockState next = context.getLevel().getBlockState(context.getClickedPos().relative(Direction.get(way, along)));
                if (next.is(this) && next.getValue(EDGE) == edge) {
                    return state.setValue(STYLE, next.getValue(STYLE)).setValue(MODE, next.getValue(MODE)).setValue(LIT, next.getValue(LIT));
                }
            }
            return state;
        }

        private static BlockState turn(BlockState state, java.util.function.UnaryOperator<Direction> how) {
            int edge = state.getValue(EDGE);
            Direction[] s = Pieces.Trim.sides(edge);
            int style = state.getValue(STYLE);
            if (style > 2) { // the end it is at turns as well
                Direction end = Direction.get(style == 3 ? Direction.AxisDirection.NEGATIVE : Direction.AxisDirection.POSITIVE, Direction.Axis.values()[edge / 4]);
                style = how.apply(end).getAxisDirection() == Direction.AxisDirection.NEGATIVE ? 3 : 4;
            }
            return state.setValue(EDGE, Pieces.Trim.edge(how.apply(s[0]), how.apply(s[1]))).setValue(STYLE, style);
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return turn(state, rotation::rotate);
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return turn(state, mirror::mirror);
        }
    }

    /** A whole block of light. */
    public static class Whole extends Lamp {
        /** Framed, nothing but light, with a cross on every side. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Whole(Properties p) {
            super(p, Mode.ON);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            int style = state.getValue(STYLE);
            if (style == 1) {
                return List.of(new Box(0, 0, 0, 16, 16, 16, glass(state)));
            }
            List<Box> out = new ArrayList<>();
            out.add(new Box(1, 1, 1, 15, 15, 15, glass(state)));
            for (int a : new int[] {0, 14}) {
                for (int b : new int[] {0, 14}) {
                    out.add(new Box(a, 0, b, a + 2, 16, b + 2));
                    out.add(new Box(2, a, b, 14, a + 2, b + 2));
                    out.add(new Box(a, b, 2, a + 2, b + 2, 14));
                }
            }
            if (style == 2) {
                double f = 0.5;
                out.add(new Box(7, 2, f, 9, 14, 16 - f));
                out.add(new Box(2, 7, f, 14, 9, 16 - f));
                out.add(new Box(f, 2, 7, 16 - f, 14, 9));
                out.add(new Box(f, 7, 2, 16 - f, 9, 14));
                out.add(new Box(7, f, 2, 9, 16 - f, 14));
                out.add(new Box(2, f, 7, 14, 16 - f, 9));
            }
            return out;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Shapes.block();
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    /** One piece of a street light. They stack to any height: the lowest gets a foot and the highest the lamp. */
    public static class Post extends Lamp {
        /** The highest piece, when no arms carry lamps instead. */
        public static final BooleanProperty TOP = BooleanProperty.create("top");
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, LOOKS - 1);
        public static final EnumProperty<Side> SIDE = EnumProperty.create("side", Side.class);
        /** What is on one side: two bits each, above those for the piece above and the one below. */
        private static final int NOTHING = 0;
        private static final int ARM = 1;
        private static final int LOW_WALL = 2;
        private static final int TALL_WALL = 3;
        /** There is ground below that it can stand on, and a block that it can be fixed to; only looked up at the side of a block. */
        private static final int GROUND = 1 << 10;
        private static final int FIXED = 1 << 11;
        /** How many blocks further than usual it lights. */
        public final int further;

        /** Where in its block the pole is: in the middle, or at one of the sides with the lamp hanging from it. */
        public enum Side implements StringRepresentable {
            NONE, SOUTH, WEST, NORTH, EAST;

            static Side of(Direction way) {
                return values()[way.get2DDataValue() + 1];
            }

            Direction way() {
                return this == NONE ? null : Direction.from2DDataValue(ordinal() - 1);
            }

            @Override
            public String getSerializedName() {
                return name().toLowerCase(java.util.Locale.ROOT);
            }
        }

        public Post(Properties p, int further) {
            super(p.dynamicShape(), Mode.NIGHT);
            this.further = further;
            registerDefaultState(defaultBlockState().setValue(TOP, true).setValue(STYLE, 0).setValue(SIDE, Side.NONE));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(TOP, STYLE, SIDE);
        }

        @Override
        protected boolean bulb(BlockState state) {
            return state.getValue(TOP);
        }

        @Override
        protected int further(BlockGetter level, BlockPos pos, BlockState state) {
            return further;
        }

        private static int beside(BlockGetter level, BlockPos pos, Direction side) {
            BlockState next = level.getBlockState(pos.relative(side));
            if (next.getBlock() instanceof Arm) {
                return next.getValue(Arm.FACING) == side ? ARM : NOTHING;
            }
            if (next.getBlock() instanceof WallBlock) {
                return switch (next.getValue(wallSide(side.getOpposite()))) {
                    case NONE -> NOTHING;
                    case LOW -> LOW_WALL;
                    case TALL -> TALL_WALL;
                };
            }
            return NOTHING;
        }

        private static EnumProperty<WallSide> wallSide(Direction side) {
            return switch (side) {
                case EAST -> WallBlock.EAST_WALL;
                case SOUTH -> WallBlock.SOUTH_WALL;
                case WEST -> WallBlock.WEST_WALL;
                default -> WallBlock.NORTH_WALL;
            };
        }

        private static int side(int place, Direction side) {
            return place >> 2 + side.get2DDataValue() * 2 & 3;
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            int out = (level.getBlockState(pos.above()).getBlock() instanceof Post ? 1 : 0) | (level.getBlockState(pos.below()).getBlock() instanceof Post ? 2 : 0);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                out |= beside(level, pos, side) << 2 + side.get2DDataValue() * 2;
            }
            Direction to = state.getValue(SIDE).way();
            if (to != null) {
                out |= level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP) ? GROUND : 0;
                out |= holds(level, pos, to) ? FIXED : 0;
            }
            return out;
        }

        private static boolean holds(BlockGetter level, BlockPos pos, Direction to) {
            BlockState wall = level.getBlockState(pos.relative(to));
            return !(wall.getBlock() instanceof WallBlock) && !(wall.getBlock() instanceof Lamp) && wall.isFaceSturdy(level, pos.relative(to), to.getOpposite());
        }

        /** The pole at the north side, with its lamp hanging to the south. */
        private List<Box> atSide(BlockState state, int place, double thick) {
            List<Box> out = new ArrayList<>();
            boolean bulb = bulb(state);
            boolean first = (place & 2) == 0;
            boolean last = (place & 1) == 0;
            double x0 = 8 - thick / 2;
            double x1 = 8 + thick / 2;
            double front = 0.5 + thick;
            double low = 0;
            if (first && (place & GROUND) != 0) {
                out.add(new Box(x0 - 2, 0, 0, x1 + 2, 1.5, front + 2));
                out.add(new Box(x0 - 1, 1.5, 0, x1 + 1, 3, front + 1));
                low = 3;
            } else if (first) {
                out.add(new Box(x0 - 0.5, 1, 0, x1 + 0.5, 2, front + 0.5));
                low = 2;
            }
            out.add(new Box(x0, low, 0.5, x1, last ? 15 : 16, front));
            if (last) {
                out.add(new Box(x0 - 0.5, 15, 0, x1 + 0.5, 16, front + 0.5));
            }
            if ((place & FIXED) != 0) {
                if (first && low < 3) {
                    out.add(new Box(5, 3, 0, 11, 6, 0.5, IRON));
                }
                if (last) {
                    out.add(new Box(5, 11, 0, 11, 14, 0.5, IRON));
                }
            }
            if (bulb) {
                for (int ring = 0; ring * 2 < further; ring += further > 2 ? 1 : 2) {
                    out.add(new Box(x0 - 0.5, 6 + ring * 1.2, 0.2, x1 + 0.5, 6.7 + ring * 1.2, front + 0.5, IRON));
                }
                List<Box> lamp = new ArrayList<>();
                hang(lamp, state.getValue(STYLE), 6, 16 - front, glass(state));
                for (Box b : lamp) {
                    out.add(new Box(b.x0(), b.y0(), 16 - b.z1(), b.x1(), b.y1(), 16 - b.z0(), b.tex()));
                }
            }
            return out;
        }

        /** Turns a box that was given as if the side were the north. */
        private static Box turned(Direction side, Box b) {
            return switch (side) {
                case SOUTH -> new Box(b.x0(), b.y0(), 16 - b.z1(), b.x1(), b.y1(), 16 - b.z0(), b.tex());
                case WEST -> new Box(b.z0(), b.y0(), b.x0(), b.z1(), b.y1(), b.x1(), b.tex());
                case EAST -> new Box(16 - b.z1(), b.y0(), b.x0(), 16 - b.z0(), b.y1(), b.x1(), b.tex());
                default -> b;
            };
        }

        /** A box that comes in from one side, given as if that were the north. */
        private static Box from(Direction side, double x0, double y0, double x1, double y1, double deep) {
            return switch (side) {
                case SOUTH -> new Box(x0, y0, 16 - deep, x1, y1, 16);
                case WEST -> new Box(0, y0, x0, deep, y1, x1);
                case EAST -> new Box(16 - deep, y0, x0, 16, y1, x1);
                default -> new Box(x0, y0, 0, x1, y1, deep);
            };
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            boolean bulb = bulb(state);
            boolean walled = false;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                walled |= side(place, side) >= LOW_WALL;
            }
            boolean slim = style == 1 || style > 5;
            Direction to = walled ? null : state.getValue(SIDE).way();
            if (to != null) {
                for (Box b : atSide(state, place, slim ? 2 : 3)) {
                    out.add(turned(to, b));
                }
                double front = slim ? 2.5 : 3.5;
                boolean arms = false;
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (side(place, side) == ARM && side.getAxis() != to.getAxis()) { // goes to the middle first and then to the pole
                        out.add(from(side, 7, 13, 9, 15, 7));
                        arms = true;
                    }
                }
                if (side(place, to.getOpposite()) == ARM) {
                    out.add(turned(to, new Box(7, 13, front, 9, 15, 16)));
                } else if (arms) {
                    out.add(turned(to, new Box(7, 13, front, 9, 15, 9)));
                }
                return out;
            }
            // in line with a wall it looks like that wall's own post
            double thick = walled && !bulb ? 8 : slim ? 2 : 3;
            double reach = bulb ? style == 0 || style == 3 ? 4.5 : style == 1 ? 6 : slim ? 7 : 4 : 8 - thick / 2;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                int what = side(place, side);
                if (what == ARM) {
                    out.add(from(side, 7, 13, 9, 15, reach));
                } else if (what != NOTHING) {
                    out.add(from(side, 5, 0, 11, what == TALL_WALL ? 16 : 14, reach));
                }
            }
            double low = 0;
            if ((place & 2) == 0 && thick < 8) {
                if (style > 5) {
                    out.add(middle(8, 0, 8, 7, 1, FRAME));
                } else {
                    out.add(middle(8, 0, 8, 8, 2, FRAME));
                    out.add(middle(8, 2, 8, 6, 2, FRAME));
                }
                low = style > 5 ? 1 : 4;
            }
            if (!bulb) {
                boolean end = (place & 1) == 0 && thick < 8;
                out.add(middle(8, low, 8, thick, (end ? 15 : 16) - low, FRAME));
                if (end) {
                    out.add(middle(8, 15, 8, thick + 1, 1, FRAME));
                }
                return out;
            }
            int glass = glass(state);
            if (low < 4) {
                out.add(middle(8, low, 8, thick, 4 - low, FRAME));
            }
            if (low == 0) {
                for (int ring = 0; ring * 2 < further; ring += further > 2 ? 1 : 2) { // one or three iron rings tell the strong ones apart
                    out.add(middle(8, 0.4 + ring * 1.2, 8, thick + 1, 0.7, IRON));
                }
            }
            switch (style) {
                case 1 -> {
                    out.add(middle(8, 4, 8, 5, 1, FRAME));
                    out.add(middle(8, 5, 8, 4, 8, glass));
                    out.add(middle(8, 13, 8, 6, 1, FRAME));
                }
                case 2 -> {
                    out.add(middle(8, 4, 8, 5, 1, FRAME));
                    globe(out, 5, 8, glass);
                    out.add(middle(8, 13, 8, 2, 1, FRAME));
                }
                case 3 -> {
                    candle(out, 4, 8, 7, 9, glass);
                    out.add(middle(8, 13, 8, 9, 1, FRAME));
                    out.add(middle(8, 14, 8, 6, 1, FRAME));
                    out.add(middle(8, 15, 8, 3, 1, FRAME));
                }
                case 4 -> {
                    out.add(middle(8, 4, 8, 5, 1, FRAME));
                    basket(out, 5, 8, glass);
                }
                case 5 -> {
                    out.add(middle(8, 4, 8, 4, 1, FRAME));
                    paper(out, 5, 8, glass);
                    out.add(middle(8, 13, 8, 10, 1, FRAME));
                    out.add(middle(8, 14, 8, 6, 1, FRAME));
                    out.add(middle(8, 15, 8, 2, 1, FRAME));
                }
                case 6 -> {
                    out.add(middle(8, 4, 8, 2, 9, FRAME));
                    out.add(middle(8, 13, 8, 12, 1, FRAME));
                    out.add(new Box(3, 12.5, 3, 13, 13, 7, glass));
                    out.add(new Box(3, 12.5, 9, 13, 13, 13, glass));
                    out.add(new Box(3, 12.5, 7, 7, 13, 9, glass));
                    out.add(new Box(9, 12.5, 7, 13, 13, 9, glass));
                }
                case 7 -> {
                    out.add(middle(8, 4, 8, 2, 7.5, FRAME));
                    ring(out, 10, 8, 13, glass);
                }
                default -> {
                    cage(out, 4, 8, 7, 9, glass);
                    out.add(middle(8, 13, 8, 9, 1, FRAME));
                    out.add(middle(8, 14, 8, 5, 1, FRAME));
                    out.add(middle(8, 15, 8, 1, 1, IRON));
                }
            }
            return out;
        }

        private BlockState join(BlockState state, LevelAccessor level, BlockPos pos) {
            int place = around(level, pos, state);
            boolean top = (place & 1) == 0;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                top &= side(place, side) != ARM;
            }
            return top ? state.setValue(TOP, true) : state.setValue(TOP, false).setValue(LIT, false);
        }

        /** Every piece of the whole post, from the bottom up. */
        private List<BlockPos> column(Level level, BlockPos pos) {
            BlockPos.MutableBlockPos at = pos.mutable();
            for (int i = 0; i < TALL && level.getBlockState(at.below()).getBlock() instanceof Post; i++) {
                at.move(Direction.DOWN);
            }
            List<BlockPos> out = new ArrayList<>();
            while (out.size() < TALL && level.getBlockState(at).getBlock() instanceof Post) {
                out.add(at.immutable());
                at.move(Direction.UP);
            }
            return out;
        }

        /** All pieces with a bulb: the top of the post, and its arms. */
        private List<BlockPos> lamps(Level level, BlockPos pos) {
            List<BlockPos> out = new ArrayList<>();
            for (BlockPos at : column(level, pos)) {
                if (bulb(level.getBlockState(at))) {
                    out.add(at);
                }
                for (Direction side : Direction.Plane.HORIZONTAL) {
                    if (beside(level, at, side) == ARM) {
                        out.add(at.relative(side));
                    }
                }
            }
            return out;
        }

        /** Redstone anywhere along the post reaches the lamp. */
        @Override
        protected boolean powered(Level level, BlockPos pos, BlockState state) {
            return column(level, pos).stream().anyMatch(level::hasNeighborSignal);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            if (level.isClientSide) {
                return;
            }
            for (BlockPos at : lamps(level, pos)) {
                BlockState lamp = level.getBlockState(at);
                if (lamp.getBlock() instanceof Lamp one && lamp.getValue(MODE) == Mode.REDSTONE) {
                    one.refresh(level, at, lamp);
                }
            }
        }

        /** Any piece switches the whole street light. */
        @Override
        protected Mode nextMode(Level level, BlockPos pos, BlockState state) {
            Mode mode = null;
            List<BlockPos> all = lamps(level, pos);
            for (BlockPos at : all) {
                BlockState lamp = level.getBlockState(at);
                mode = mode == null ? lamp.getValue(MODE).next() : mode;
                ((Lamp) lamp.getBlock()).setMode(level, at, lamp, mode);
            }
            for (BlockPos at : column(level, pos)) { // a piece that becomes the top later does the same
                if (mode != null && !all.contains(at)) {
                    setMode(level, at, level.getBlockState(at), mode);
                }
            }
            return mode;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = look(state, STYLE, player, "look");
            for (BlockPos at : column(level, pos)) {
                if (!at.equals(pos)) {
                    level.setBlock(at, level.getBlockState(at).setValue(STYLE, next.getValue(STYLE)), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                }
            }
            for (BlockPos at : lamps(level, pos)) {
                BlockState lamp = level.getBlockState(at);
                if (lamp.getBlock() instanceof Arm) {
                    level.setBlock(at, lamp.setValue(Arm.STYLE, next.getValue(STYLE)), UPDATE_CLIENTS | UPDATE_KNOWN_SHAPE);
                }
            }
            return next;
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState state = defaultBlockState();
            BlockPos pos = context.getClickedPos();
            BlockState next = context.getLevel().getBlockState(pos.below());
            if (!(next.getBlock() instanceof Post)) {
                next = context.getLevel().getBlockState(pos.above());
            }
            if (next.getBlock() instanceof Post) {
                state = state.setValue(STYLE, next.getValue(STYLE)).setValue(MODE, next.getValue(MODE)).setValue(SIDE, next.getValue(SIDE));
            } else {
                state = state.setValue(SIDE, where(context));
            }
            return join(state, context.getLevel(), pos);
        }

        /** Used on the side of a block it is fixed there; on the ground while sneaking it stands at the nearest edge. */
        private static Side where(BlockPlaceContext context) {
            Direction on = context.getClickedFace();
            if (on.getAxis().isHorizontal()) {
                return !context.isSecondaryUseActive() && holds(context.getLevel(), context.getClickedPos(), on.getOpposite()) ? Side.of(on.getOpposite()) : Side.NONE;
            }
            if (!context.isSecondaryUseActive()) {
                return Side.NONE;
            }
            double x = context.getClickLocation().x - context.getClickedPos().getX() - 0.5;
            double z = context.getClickLocation().z - context.getClickedPos().getZ() - 0.5;
            return Side.of(Math.abs(x) > Math.abs(z) ? x > 0 ? Direction.EAST : Direction.WEST : z > 0 ? Direction.SOUTH : Direction.NORTH);
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            Direction to = state.getValue(SIDE).way();
            return to == null ? state : state.setValue(SIDE, Side.of(rotation.rotate(to)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            Direction to = state.getValue(SIDE).way();
            return to == null ? state : state.setValue(SIDE, Side.of(mirror.mirror(to)));
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return join(state, level, pos);
        }
    }

    /** Sticks out from a street light, or from a wall, with a lamp at its end. */
    public static class Arm extends Lamp {
        /** Away from the post. */
        public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, LOOKS - 1);

        public Arm(Properties p) {
            super(p, Mode.NIGHT);
            registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(FACING, STYLE);
        }

        @Override
        public Direction front(BlockState state) {
            return state.getValue(FACING);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return gap(level, pos, state.getValue(FACING));
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            if (place > 0) {
                out.add(new Box(7, 13, 16, 9, 15, 16 + place));
            }
            hang(out, state.getValue(STYLE), 6, 16, glass(state));
            return out;
        }

        /** As strong as the post it is on. */
        @Override
        protected int further(BlockGetter level, BlockPos pos, BlockState state) {
            return level.getBlockState(pos.relative(state.getValue(FACING).getOpposite())).getBlock() instanceof Post post ? post.further : 0;
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            if (side == state.getValue(FACING).getOpposite()) {
                level.scheduleTick(pos, this, 1);
            }
            return state;
        }

        @Override
        protected boolean powered(Level level, BlockPos pos, BlockState state) {
            BlockPos behind = pos.relative(state.getValue(FACING).getOpposite());
            BlockState post = level.getBlockState(behind);
            return level.hasNeighborSignal(pos) || post.getBlock() instanceof Post block && block.powered(level, behind, post);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return look(state, STYLE, player, "look");
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction on = context.getClickedFace();
            BlockState state = defaultBlockState().setValue(FACING, on.getAxis().isVertical() ? context.getHorizontalDirection().getOpposite() : on);
            BlockState post = context.getLevel().getBlockState(context.getClickedPos().relative(state.getValue(FACING).getOpposite()));
            return post.getBlock() instanceof Post ? state.setValue(STYLE, post.getValue(Post.STYLE)).setValue(MODE, post.getValue(MODE)) : state;
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
        }
    }
}
