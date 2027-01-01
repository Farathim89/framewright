package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.common.ForgeHooks;

/** What lifts things: the chains of a drawbridge, the winch that works it, and a crane. */
public final class Hoists {
    private Hoists() {
    }

    /** A ring on the wall. From it a chain runs to the far end of the drawbridge below, wherever that is now. */
    public static class BridgeChain extends Basic.Turned {
        /** Iron chain or rope. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 1);
        private static final int ASIDE = 3;
        private static final int DEEP = 20;

        public BridgeChain(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new ChainEntity(pos, state);
        }

        /** In the hand it shows some of its chain; in the world that is drawn on its way to the bridge. */
        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return 1;
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            out.add(new Box(4, 4, 14, 12, 12, 16));
            for (double x : new double[] {5, 10}) {
                for (double y : new double[] {5, 10}) {
                    out.add(new Box(x, y, 13.6, x + 1, y + 1, 14, IRON));
                }
            }
            out.add(new Box(7, 8.5, 12, 9, 10, 14, IRON));
            out.add(new Box(6, 9, 11, 7, 10, 12.5, IRON));
            out.add(new Box(9, 9, 11, 10, 10, 12.5, IRON));
            out.add(new Box(6, 6, 11, 7, 9, 12, IRON));
            out.add(new Box(9, 6, 11, 10, 9, 12, IRON));
            out.add(new Box(6, 5, 11, 10, 6, 12, IRON));
            if (place == 0) {
                for (int i = 0; i < 3; i++) {
                    out.add(new Box(7.4, 3.5 - i * 2.5, 11, 8.6, 5.5 - i * 2.5, 12, state.getValue(STYLE) == 0 ? IRON : WAX));
                }
            }
            return out;
        }

        /** The far end of the nearest drawbridge below that points the same way, or null. */
        public static Vec3 end(BlockGetter level, BlockPos pos, BlockState state) {
            Direction front = state.getValue(FACING);
            Direction side = front.getClockWise();
            for (int i = 0; i <= ASIDE; i++) {
                for (int s : i == 0 ? new int[] {0} : new int[] {i, -i}) {
                    for (int d = 0; d <= DEEP; d++) {
                        BlockPos at = pos.relative(side, s).below(d);
                        BlockState found = level.getBlockState(at);
                        if (!(found.getBlock() instanceof Drawbridge) || found.getValue(FACING) != front) {
                            continue;
                        }
                        BlockPos hinge = Drawbridge.hinge(level, at, found);
                        int length = Drawbridge.length(level, hinge, found);
                        boolean up = found.getValue(Drawbridge.UP);
                        double along = up ? -0.3 : length - 0.65;
                        double beside = s == 0 ? 0 : -Math.signum(s) * 0.35;
                        return new Vec3(hinge.getX() + 0.5 + front.getStepX() * along + side.getStepX() * beside, hinge.getY() + (up ? length - 0.15 : 1),
                            hinge.getZ() + 0.5 + front.getStepZ() * along + side.getStepZ() * beside);
                    }
                }
            }
            return null;
        }

        /** Where the chain starts. */
        public static Vec3 start(BlockPos pos, BlockState state) {
            Direction front = state.getValue(FACING);
            return new Vec3(pos.getX() + 0.5 - front.getStepX() * 0.22, pos.getY() + 0.36, pos.getZ() + 0.5 - front.getStepZ() * 0.22);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            Direction face = context.getClickedFace();
            return face.getAxis().isHorizontal() ? defaultBlockState().setValue(FACING, face) : super.getStateForPlacement(context);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    public static class ChainEntity extends CoverEntity {
        private static final int OFTEN = 5;
        private long looked = Long.MIN_VALUE;
        private Vec3 end;

        public ChainEntity(BlockPos pos, BlockState state) {
            super(Framewright.CHAIN_ENTITY.get(), pos, state);
        }

        /** Looks for the bridge now and then, as nobody tells it when that moves. */
        public Vec3 end() {
            long now = level.getGameTime();
            if (now >= looked + OFTEN || now < looked || looked == Long.MIN_VALUE) {
                looked = now;
                end = BridgeChain.end(level, worldPosition, getBlockState());
            }
            return end;
        }

        @Override
        public AABB getRenderBoundingBox() {
            return new AABB(worldPosition).inflate(BridgeChain.DEEP);
        }
    }

    /** Opens and closes the nearest drawbridge and the nearest portcullis together. */
    public static class Winch extends Basic.Turned {
        public static final int REACH = 12;
        /** Rope, chain, or a big wheel. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);
        /** How far the crank is round. */
        public static final IntegerProperty TURN = IntegerProperty.create("turn", 0, 3);
        public static final BooleanProperty POWERED = BlockStateProperties.POWERED;

        public Winch(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(TURN, 0).setValue(POWERED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, TURN, POWERED);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            int turn = state.getValue(TURN);
            for (double x : new double[] {1, 12}) {
                out.add(new Box(x, 0, 3, x + 2, 2, 13));
                out.add(new Box(x, 2, 6, x + 2, 12, 10));
            }
            out.add(new Box(3, 0, 7, 12, 1.5, 9));
            out.add(new Box(3, 6, 6, 12, 10, 10, style == 1 ? IRON : FRAME));
            for (double x = 4; x < 11; x += 1.5) { // what is wound up on it
                out.add(new Box(x, 5.4, 5.4, x + 1, 10.6, 10.6, style == 1 ? IRON : WAX));
            }
            out.add(new Box(14, 7.3, 7.3, 15.2, 8.7, 8.7, IRON));
            // the crank turns in the plane of y and z around 8, 8
            double[][] ways = {{1, 0}, {0, -1}, {-1, 0}, {0, 1}};
            if (style == 2) {
                for (double[] w : ways) {
                    out.add(round(w, 0, 6, 0.6, 14.4, 15.2, FRAME));
                }
                out.add(new Box(14.4, 13, 4, 15.2, 14, 12));
                out.add(new Box(14.4, 2, 4, 15.2, 3, 12));
                out.add(new Box(14.4, 4, 2, 15.2, 12, 3));
                out.add(new Box(14.4, 4, 13, 15.2, 12, 14));
                out.add(round(ways[turn], 5, 6.5, 0.7, 15.2, 16, IRON)); // the one handle that shows it turn
            } else {
                out.add(round(ways[turn], 0, 5.5, 0.7, 15.2, 16, IRON));
                double[] w = ways[turn];
                double y = 8 + w[0] * 5;
                double z = 8 + w[1] * 5;
                out.add(new Box(13.2, y - 0.8, z - 0.8, 16, y + 0.8, z + 0.8, FRAME));
            }
            return out;
        }

        private static Box round(double[] way, double from, double to, double half, double x0, double x1, int tex) {
            double y0 = 8 + way[0] * from;
            double y1 = 8 + way[0] * to;
            double z0 = 8 + way[1] * from;
            double z1 = 8 + way[1] * to;
            boolean tall = way[0] != 0;
            return new Box(x0, Math.min(y0, y1) - (tall ? 0 : half), Math.min(z0, z1) - (tall ? half : 0), x1, Math.max(y0, y1) + (tall ? 0 : half), Math.max(z0, z1) + (tall ? half : 0), tex);
        }

        private static BlockPos near(Level level, BlockPos pos, Class<?> kind) {
            Optional<BlockPos> found = BlockPos.findClosestMatch(pos, REACH, REACH, p -> level.isLoaded(p) && kind.isInstance(level.getBlockState(p).getBlock()));
            return found.map(BlockPos::immutable).orElse(null);
        }

        /** Whoever may not use the gate itself may not use it from here either. */
        private static boolean may(Level level, BlockPos pos, Player player) {
            return player == null || level.mayInteract(player, pos)
                && !ForgeHooks.onRightClickBlock(player, InteractionHand.MAIN_HAND, pos, new BlockHitResult(Vec3.atCenterOf(pos), Direction.UP, pos, false)).isCanceled();
        }

        /** Open means that the way is free: the bridge is down and the portcullis is up. Without a wish it changes what there is. */
        void work(Level level, BlockPos pos, BlockState state, Player player, Boolean wish) {
            BlockPos bridge = near(level, pos, Drawbridge.class);
            BlockPos gate = near(level, pos, Panels.Portcullis.class);
            if (bridge == null && gate == null) {
                tell(player, "winch_none");
                return;
            }
            if (bridge != null && !may(level, bridge, player) || gate != null && !may(level, gate, player)) {
                tell(player, "winch_not_yours");
                return;
            }
            boolean open = wish != null ? wish
                : bridge != null ? level.getBlockState(bridge).getValue(Drawbridge.UP) : !level.getBlockState(gate).getValue(Panels.Panel.OPEN);
            if (bridge != null && level.getBlockState(bridge).getBlock() instanceof Drawbridge block && !block.move(level, bridge, level.getBlockState(bridge), !open)) {
                tell(player, "drawbridge_room");
                return; // a gate that closes alone would only look as if it had worked
            }
            if (gate != null && level.getBlockState(gate).getBlock() instanceof Panels.Panel block) {
                block.open(level, gate, level.getBlockState(gate), open);
            }
            if (state.getValue(TURN) == 0) {
                level.setBlock(pos, state.setValue(TURN, 1), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                level.scheduleTick(pos, this, 3);
            }
            level.playSound(null, pos, SoundEvents.CHAIN_PLACE, SoundSource.BLOCKS, 1, 0.7F);
        }

        private static void tell(Player player, String what) {
            if (player != null) {
                Cover.say(player, what);
            }
        }

        @Override
        public void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
            if (state.getValue(TURN) != 0) {
                BlockState next = state.cycle(TURN);
                level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                level.playSound(null, pos, SoundEvents.CHAIN_STEP, SoundSource.BLOCKS, 0.8F, 0.8F);
                if (next.getValue(TURN) != 0) {
                    level.scheduleTick(pos, this, 3);
                }
            }
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                work(level, pos, state, player, null);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public void neighborChanged(BlockState state, Level level, BlockPos pos, Block block, BlockPos from, boolean moving) {
            super.neighborChanged(state, level, pos, block, from, moving);
            boolean powered = !level.isClientSide && level.hasNeighborSignal(pos);
            if (!level.isClientSide && powered != state.getValue(POWERED)) {
                BlockState next = state.setValue(POWERED, powered);
                level.setBlock(pos, next, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
                work(level, pos, next, null, powered);
            }
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return super.getStateForPlacement(context).setValue(POWERED, context.getLevel().hasNeighborSignal(context.getClickedPos()));
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }
    }

    /** A mast of any height. Its top piece has the arm, which reaches over the water in front of it. */
    public static class Crane extends Basic.Turned {
        /** Only the hook, a crate, a net full of goods, or a barrel. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);
        /** How far down the rope hangs. */
        public static final IntegerProperty ROPE = IntegerProperty.create("rope", 0, 3);
        private static final int TALL = 32;
        private static final int ABOVE = 1;
        private static final int BELOW = 2;

        public Crane(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0).setValue(ROPE, 1));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, ROPE);
        }

        @Override
        public int around(BlockGetter level, BlockPos pos, BlockState state) {
            return (level.getBlockState(pos.above()).is(this) ? ABOVE : 0) | (level.getBlockState(pos.below()).is(this) ? BELOW : 0);
        }

        private static Box middle(double z, double wide, double y0, double y1, int tex) {
            return new Box(8 - wide / 2, y0, z - wide / 2, 8 + wide / 2, y1, z + wide / 2, tex);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            out.add(middle(8, 5, 0, 16, FRAME));
            if ((place & BELOW) == 0) {
                out.add(middle(8, 10, 0, 2, FRAME));
                out.add(middle(8, 7, 2, 4, FRAME));
            }
            if ((place & ABOVE) != 0) {
                return out;
            }
            out.add(middle(8, 6, 15, 17, IRON));
            out.add(new Box(6.5, 12, -32, 9.5, 15, 5.5)); // the arm, with a strut below it
            for (int i = 0; i < 5; i++) {
                out.add(new Box(7, 2 + i * 2, 3.5 - i * 2, 9, 4.5 + i * 2, 5.5 - i * 2));
            }
            out.add(new Box(6.5, 12, 10.5, 9.5, 15, 18));
            out.add(new Box(5, 9, 15, 11, 16, 21, IRON)); // what holds the balance
            out.add(new Box(6, 11, -30, 10, 12, -26, IRON));
            double end = 8 - 16 * state.getValue(ROPE);
            out.add(middle(-28, 1, end, 11, WAX));
            switch (state.getValue(STYLE)) {
                case 1 -> {
                    load(out, end);
                    out.add(middle(-28, 12, end - 15, end - 3, FRAME));
                    for (double x : new double[] {1.7, 12.3}) {
                        out.add(new Box(x, end - 15.3, -34.3, x + 2, end - 2.7, -21.7));
                    }
                }
                case 2 -> {
                    load(out, end);
                    out.add(middle(-28, 6, end - 5, end - 3, NET));
                    out.add(middle(-28, 11, end - 13, end - 5, NET));
                    out.add(middle(-28, 9, end - 12, end - 6, FRAME));
                    out.add(middle(-28, 7, end - 15, end - 13, NET));
                }
                case 3 -> {
                    load(out, end);
                    out.add(middle(-28, 9, end - 15, end - 3, FRAME));
                    for (double y : new double[] {13, 6}) {
                        out.add(middle(-28, 9.8, end - y, end - y + 1.2, IRON));
                    }
                }
                default -> {
                    out.add(middle(-28, 2.4, end - 2, end, IRON));
                    out.add(new Box(7.4, end - 5, -28.6, 8.6, end - 2, -27.4, IRON));
                    out.add(new Box(7.4, end - 6, -28.6, 8.6, end - 5, -25.4, IRON));
                    out.add(new Box(7.4, end - 5, -26.4, 8.6, end - 3.6, -25.4, IRON));
                }
            }
            return out;
        }

        /** Ropes that spread to the load. */
        private static void load(List<Box> out, double end) {
            out.add(middle(-28, 2.4, end - 1, end, IRON));
            out.add(new Box(3.5, end - 2, -28.4, 12.5, end - 1, -27.6, WAX));
            for (double x : new double[] {3.5, 11.7}) {
                out.add(new Box(x, end - 3, -28.4, x + 0.8, end - 2, -27.6, WAX));
            }
        }

        private BlockPos top(BlockGetter level, BlockPos pos) {
            BlockPos at = pos;
            for (int i = 0; i < TALL && level.getBlockState(at.above()).is(this); i++) {
                at = at.above();
            }
            return at;
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!player.getItemInHand(hand).isEmpty() || hand != InteractionHand.MAIN_HAND || !player.mayBuild()) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                BlockPos top = top(level, pos);
                BlockState now = level.getBlockState(top);
                level.setBlock(top, player.isSecondaryUseActive() ? now.cycle(ROPE) : now.setValue(FACING, now.getValue(FACING).getClockWise()), Block.UPDATE_ALL);
                level.playSound(null, top, player.isSecondaryUseActive() ? SoundEvents.CHAIN_PLACE : SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 0.7F, 0.6F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            BlockPos top = top(level, pos);
            if (!top.equals(pos)) {
                level.setBlock(top, level.getBlockState(top).cycle(STYLE), Block.UPDATE_ALL);
                return state;
            }
            return state.cycle(STYLE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            BlockState below = context.getLevel().getBlockState(context.getClickedPos().below());
            if (below.is(this)) { // the arm moves up with the new piece
                return below.setValue(Cover.GLOW, false);
            }
            return defaultBlockState().setValue(FACING, context.getHorizontalDirection());
        }

        @Override
        public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
            super.setPlacedBy(level, pos, state, placer, stack);
            if (!level.isClientSide && placer instanceof Player player && level.getBlockState(pos.below()).is(this)) {
                Bridge.paint(this, state, level, pos, player, pos.below());
            }
        }

        /** Used anywhere on a crane, one more makes it taller. */
        public static class Item extends Bridge.PartItem {
            public Item(Block block, Properties p) {
                super(block, p, 4);
            }

            @Override
            public InteractionResult place(BlockPlaceContext context) {
                BlockPos on = on(context);
                if (context.isSecondaryUseActive() || context.replacingClickedOnBlock() || !(context.getLevel().getBlockState(on).getBlock() instanceof Crane crane)) {
                    return super.place(context);
                }
                return put(context, crane.top(context.getLevel(), on).above(), Direction.UP);
            }
        }
    }
}
