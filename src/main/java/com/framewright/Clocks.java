package com.framewright;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A clock for walls and towers, and the bell that goes with it. */
public final class Clocks {
    public static final int HOUR = 1000;
    public static final int DAY = 24 * HOUR;
    /** A day starts at six in the morning. */
    private static final int MORNING = 6;

    private Clocks() {
    }

    /** Hours since midnight, with parts. */
    public static double hours(double dayTime) {
        return ((dayTime / HOUR + MORNING) % 24 + 24) % 24;
    }

    /** Only the middle is a block; a big face lies on the wall around it. */
    public static class Clock extends Basic.Turned implements Moving {
        /** All twelve hours, only four of them, or no face behind the hands. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
        /** One, three or five blocks wide. */
        public static final IntegerProperty SIZE = IntegerProperty.create("size", 0, 2);
        private static final double[] RADIUS = {8, 24, 40};

        public Clock(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(SIZE, 1));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, SIZE);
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
        public int copies(BlockState state) {
            return 1;
        }

        @Override
        public double reach(BlockState state) {
            return 3;
        }

        @Override
        public boolean clothWears() {
            return false;
        }

        /** The middle part is the hand for the hours. Both go around with the sun, which is backwards for the one who counts from the wall. */
        @Override
        public double turn(Entity entity, BlockState state, float partial, boolean middle) {
            Level level = entity.getLevel();
            double hours = hours(level.getDayTime() % DAY + (level.getGameRules().getBoolean(GameRules.RULE_DAYLIGHT) ? partial : 0));
            return middle ? -hours % 12 * 30 : -(hours % 1) * 360;
        }

        private static void disc(List<Box> out, double radius, double step, double z0, double z1, int tex) {
            for (double y = -radius; y < radius - 1e-6; y += step) {
                double half = Math.sqrt(Math.max(0, radius * radius - Math.pow(y + step / 2, 2)));
                out.add(new Box(8 - half, 8 + y, z0, 8 + half, 8 + y + step, z1, tex));
            }
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int which = place & WHICH;
            int style = state.getValue(STYLE);
            double r = which == HELD ? 8 : RADIUS[state.getValue(SIZE)];
            double big = Math.sqrt(r / 8);
            if (which == HELD || which == STILL) {
                double edge = r / 8 * 0.9 + 0.3;
                if (style < 2) {
                    disc(out, r, r / 8, 14.2, 16, FRAME);
                    disc(out, r - edge, r / 10, 13.6, 14.2, CLOTH);
                } else { // a ring
                    for (double y = -r; y < r - 1e-6; y += r / 12) {
                        double at = y + r / 24;
                        double outer = Math.sqrt(Math.max(0, r * r - at * at));
                        double inner = Math.sqrt(Math.max(0, (r - edge * 1.4) * (r - edge * 1.4) - at * at));
                        if (inner < 0.1) {
                            out.add(new Box(8 - outer, 8 + y, 14.2, 8 + outer, 8 + y + r / 12, 16));
                        } else {
                            out.add(new Box(8 - outer, 8 + y, 14.2, 8 - inner, 8 + y + r / 12, 16));
                            out.add(new Box(8 + inner, 8 + y, 14.2, 8 + outer, 8 + y + r / 12, 16));
                        }
                    }
                }
                for (int i = 0; i < 12; i++) {
                    boolean main = i % 3 == 0;
                    if (!main && style == 1) {
                        continue;
                    }
                    double turn = Math.toRadians(i * 30);
                    double far = r - edge * (style == 2 ? 0.7 : 2) - 0.1 * r;
                    double half = (main ? 0.075 : 0.045) * r;
                    double x = 8 + Math.sin(turn) * far;
                    double y = 8 + Math.cos(turn) * far;
                    boolean flat = i % 6 == 3;
                    double tall = main ? half * 1.7 : half;
                    out.add(new Box(x - (flat ? tall : half), y - (flat ? half : tall), 13.3, x + (flat ? tall : half), y + (flat ? half : tall), style == 2 ? 14.3 : 13.6, INK));
                }
                out.add(new Box(8 - big, 8 - big, 11.6, 8 + big, 8 + big, style == 2 ? 16 : 13.6, IRON));
            }
            if (which == HELD || which == MIDDLE) {
                hand(out, r * 0.5, big * 0.8, 12.9, 13.3);
            }
            if (which == HELD) { // ten past ten is not possible with straight boxes, but nine o'clock is
                out.add(new Box(8, 8 - big * 0.5, 12.2, 8 + r * 0.72, 8 + big * 0.5, 12.6, INK));
            } else if (which == PART) {
                hand(out, r * 0.76, big * 0.55, 12.2, 12.6);
            }
            return out;
        }

        private static void hand(List<Box> out, double length, double half, double z0, double z1) {
            out.add(new Box(8 - half, 8 - length * 0.18, z0, 8 + half, 8 + length * 0.85, z1, INK));
            out.add(new Box(8 - half * 0.5, 8 + length * 0.85, z0, 8 + half * 0.5, 8 + length, z1, INK));
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return switch (state.getValue(FACING)) {
                case EAST -> Block.box(0, 0, 0, 4, 16, 16);
                case SOUTH -> Block.box(0, 0, 0, 16, 16, 4);
                case WEST -> Block.box(12, 0, 0, 16, 16, 16);
                default -> Block.box(0, 0, 12, 16, 16, 16);
            };
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face) : super.getStateForPlacement(context);
        }

        /** An empty hand asks for the time, and while sneaking it makes it bigger. */
        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                if (player.isShiftKeyDown()) {
                    level.setBlock(pos, state.cycle(SIZE), Block.UPDATE_ALL);
                } else {
                    double hours = hours(level.getDayTime());
                    player.displayClientMessage(Component.translatable("message.framewright.time", String.format(java.util.Locale.ROOT, "%d:%02d", (int) hours, (int) (hours % 1 * 60))), true);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    /** Hangs below something, or between two posts of its own. */
    public static class Bell extends Basic.Turned implements Moving {
        public static final BooleanProperty STAND = BooleanProperty.create("stand");
        /** Rings in the morning and the evening, strikes every hour, or only when someone rings it. */
        public static final IntegerProperty WHEN = IntegerProperty.create("when", 0, 2);
        public static final IntegerProperty SIZE = IntegerProperty.create("size", 0, 2);
        public static final BooleanProperty POWERED = BlockStateProperties.POWERED;
        private static final double[] HIGH = {9, 17, 27};
        private static final int STROKES = 3;
        private static final int APART = 34;

        public Bell(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STAND, false).setValue(WHEN, 0).setValue(SIZE, 0).setValue(POWERED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STAND, WHEN, SIZE, POWERED);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new BellEntity(pos, state);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return STILL;
        }

        @Override
        public int copies(BlockState state) {
            return 1;
        }

        @Override
        public double reach(BlockState state) {
            return 3;
        }

        @Override
        public boolean hasCloth() {
            return false;
        }

        @Override
        public boolean clothWears() {
            return false;
        }

        @Override
        public double pivot(BlockState state) {
            return state.getValue(STAND) ? HIGH[state.getValue(SIZE)] + 4 : 12;
        }

        @Override
        public double turn(Entity entity, BlockState state, float partial, boolean middle) {
            double since = entity.sinceRung(partial);
            return since > 200 ? 0 : (middle ? 24 : 15) * Math.sin(since * 0.33 / (1 + state.getValue(SIZE) * 0.35) - (middle ? 0.5 : 0)) * Math.exp(-since / 38);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int which = place & WHICH;
            double high = HIGH[which == HELD ? 0 : state.getValue(SIZE)];
            double top = which == HELD ? 12 : pivot(state);
            double half = high * 0.47;
            if (which == HELD || which == STILL) {
                double reach = half + 1.5;
                out.add(new Box(8 - reach, top, 6.3, 8 + reach, top + 3, 9.7));
                if (which == STILL && state.getValue(STAND)) {
                    for (double x : new double[] {8 - reach - 2, 8 + reach}) {
                        out.add(new Box(x, 0, 6.5, x + 2, top + 4, 9.5));
                        out.add(new Box(x - 0.5, 0, 4, x + 2.5, 1.5, 12));
                    }
                } else {
                    for (double x : new double[] {8 - reach + 0.5, 8 + reach - 2}) {
                        out.add(new Box(x, top + 3, 7.2, x + 1.5, 16, 8.8, IRON));
                    }
                }
            }
            if (which == HELD || which == PART) {
                out.add(Lights.middle(8, top - 1, 8, high * 0.12 + 0.6, 1.2, IRON));
                // one long straight waist between a round head and a wide lip: many even steps look like a beehive
                double[] wide = {0.46, 0.6, 0.67, 0.75, 0.87, 1};
                double[] tall = {0.07, 0.07, 0.52, 0.12, 0.1, 0.12};
                double y = top - 1;
                for (int i = 0; i < wide.length; i++) {
                    double step = (high - 1) * tall[i];
                    y -= step;
                    double w = half * wide[i];
                    out.add(new Box(8 - w, y, 8 - w * 0.72, 8 + w, y + step, 8 + w * 0.72, BRASS));
                    out.add(new Box(8 - w * 0.72, y + 0.01, 8 - w, 8 + w * 0.72, y + step - 0.01, 8 + w, BRASS));
                }
            }
            if (which == MIDDLE) { // the clapper
                out.add(Lights.middle(8, top - high - high * 0.1, 8, high * 0.16, high * 0.16, INK));
            }
            return out;
        }

        @Override
        public VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
            return Block.box(2, 0, 2, 14, 16, 14);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return super.getStateForPlacement(context).setValue(STAND, context.getClickedFace() == Direction.UP)
                .setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
        }

        public static void ring(Level level, BlockPos pos, BlockState state) {
            int size = state.getValue(SIZE);
            level.blockEvent(pos, state.getBlock(), 1, 0);
            level.playSound(null, pos, SoundEvents.BELL_BLOCK, SoundSource.BLOCKS, 2 + size * 1.5F, 1 - size * 0.22F);
        }

        @SuppressWarnings("deprecation")
        @Override
        public boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
            return level.getBlockEntity(pos) instanceof BellEntity bell && bell.triggerEvent(id, param);
        }

        /** An empty hand rings it, and while sneaking it makes it bigger. */
        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND || !player.getMainHandItem().isEmpty()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                if (player.isShiftKeyDown()) {
                    level.setBlock(pos, state.cycle(SIZE), Block.UPDATE_ALL);
                } else {
                    ring(level, pos, state);
                }
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockState next = state.cycle(WHEN);
            Cover.say(player, "bell" + next.getValue(WHEN));
            return next;
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            super.neighborChanged(state, level, pos, block, from, moving);
            boolean powered = !level.isClientSide && level.hasNeighborSignal(pos);
            if (!level.isClientSide && powered != state.getValue(POWERED)) {
                level.setBlock(pos, state.setValue(POWERED, powered), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                if (powered) {
                    ring(level, pos, state);
                }
            }
        }

        /** How often it is struck between two times of the day, or 0. Sleeping through the night still rings the morning in. */
        public static int strokes(int when, long before, long now) {
            long hour = Math.floorDiv(now, HOUR);
            if (when == 2 || now <= before || hour == Math.floorDiv(before, HOUR)) {
                return 0;
            }
            if (when == 1) {
                int twelve = (int) Math.floorMod(hour + MORNING, 12L);
                return twelve == 0 ? 12 : twelve;
            }
            return Math.floorDiv(now, 12 * HOUR) != Math.floorDiv(before, 12 * HOUR) ? STROKES : 0;
        }

        @SuppressWarnings("unchecked")
        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide || type != Framewright.BELL_ENTITY.get() ? null : (l, pos, now, entity) -> ((BellEntity) entity).tick(l, pos, now);
        }
    }

    /** Listens for the hours. */
    public static class BellEntity extends Moving.Entity {
        private long before = Long.MIN_VALUE;
        private int left;
        private int wait;

        public BellEntity(BlockPos pos, BlockState state) {
            super(Framewright.BELL_ENTITY.get(), pos, state);
        }

        void tick(Level level, BlockPos pos, BlockState state) {
            long now = level.getDayTime();
            if (before != Long.MIN_VALUE) {
                int strokes = Bell.strokes(state.getValue(Bell.WHEN), before, now);
                if (strokes > 0) {
                    left = strokes;
                    wait = 0;
                }
            }
            before = now;
            if (left > 0 && --wait <= 0) {
                left--;
                wait = Bell.APART;
                Bell.ring(level, pos, state);
            }
        }
    }
}
