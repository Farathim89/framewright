package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Containers;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Chair, table, shelf and cabinet. */
public final class Furniture {
    private Furniture() {
    }

    public static class Chair extends Basic.Turned {
        /** Slatted back, solid back, stool, armchair. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 3);

        public Chair(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            for (int i = 0; i < 4; i++) {
                double x = i % 2 == 0 ? 2 : 12;
                double z = i < 2 ? 2 : 12;
                out.add(new Box(x, 0, z, x + 2, 7, z + 2));
            }
            out.add(new Box(2, 7, 2, 14, 9, 14));
            if (style == 0) {
                out.add(new Box(2, 9, 12, 4, 16, 14));
                out.add(new Box(12, 9, 12, 14, 16, 14));
                out.add(new Box(4, 10.5, 12.5, 12, 12, 13.5));
                out.add(new Box(4, 13.5, 12.5, 12, 15.5, 13.5));
            } else if (style != 2) {
                out.add(new Box(2, 9, 12, 14, 16, 14));
            }
            if (style == 3) {
                out.add(new Box(1, 7, 2, 3, 12, 14));
                out.add(new Box(13, 7, 2, 15, 12, 14));
            }
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (player.isShiftKeyDown() || player.isPassenger() || !player.getItemInHand(hand).isEmpty() || hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide && !SeatEntity.sit(level, pos, state.getValue(FACING), player)) {
                return InteractionResult.CONSUME;
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }

        @Override
        public boolean joins() {
            return false;
        }
    }

    /** Tables beside each other become one, with legs at the corners only. */
    public static class Table extends Basic {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 1);
        private static final Map<Direction, BooleanProperty> SIDES = PipeBlock.PROPERTY_BY_DIRECTION;

        public Table(Properties p) {
            super(p);
            BlockState state = defaultBlockState().setValue(STYLE, 0);
            for (Direction side : Direction.Plane.HORIZONTAL) {
                state = state.setValue(SIDES.get(side), false);
            }
            registerDefaultState(state);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE, PipeBlock.NORTH, PipeBlock.EAST, PipeBlock.SOUTH, PipeBlock.WEST);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            out.add(new Box(0, 13, 0, 16, 16, 16));
            if (state.getValue(STYLE) == 1) {
                out.add(new Box(6, 2, 6, 10, 13, 10));
                out.add(new Box(3, 0, 3, 13, 2, 13));
                return out;
            }
            for (int i = 0; i < 4; i++) {
                boolean west = i % 2 == 0;
                boolean north = i < 2;
                if (!state.getValue(west ? PipeBlock.WEST : PipeBlock.EAST) && !state.getValue(north ? PipeBlock.NORTH : PipeBlock.SOUTH)) {
                    double x = west ? 1 : 12;
                    double z = north ? 1 : 12;
                    out.add(new Box(x, 0, z, x + 3, 13, z + 3));
                }
            }
            return out;
        }

        private BlockState join(BlockState state, LevelAccessor level, BlockPos pos) {
            for (Direction side : Direction.Plane.HORIZONTAL) {
                state = state.setValue(SIDES.get(side), level.getBlockState(pos.relative(side)).is(this));
            }
            return state;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext context) {
            return join(defaultBlockState(), context.getLevel(), context.getClickedPos());
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return join(state, level, pos);
        }

        @Override
        public BlockState rotate(BlockState state, Rotation rotation) {
            BlockState out = state;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                out = out.setValue(SIDES.get(rotation.rotate(side)), state.getValue(SIDES.get(side)));
            }
            return out;
        }

        @Override
        public BlockState mirror(BlockState state, Mirror mirror) {
            BlockState out = state;
            for (Direction side : Direction.Plane.HORIZONTAL) {
                out = out.setValue(SIDES.get(mirror.mirror(side)), state.getValue(SIDES.get(side)));
            }
            return out;
        }
    }

    /** Furniture that holds items. */
    public abstract static class Store extends Basic.Turned {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        Store(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(STYLE);
        }

        public abstract int size();

        /** Whether everyone can see and take every single thing. */
        public boolean shows() {
            return false;
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new StoreEntity(pos, state);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
            if (!state.is(next.getBlock()) && level.getBlockEntity(pos) instanceof StoreEntity store) {
                Containers.dropContents(level, pos, store.items());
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
            return level.getBlockEntity(pos) instanceof StoreEntity store ? AbstractContainerMenu.getRedstoneSignalFromContainer(store.items()) : 0;
        }
    }

    /** Shows six items: three on each board. */
    public static class Shelf extends Store {
        public Shelf(Properties p) {
            super(p);
        }

        @Override
        public int size() {
            return 6;
        }

        @Override
        public boolean shows() {
            return true;
        }

        /** The place that was clicked. */
        public int which(BlockState state, BlockPos pos, Vec3 hit) {
            return slot(state, pos, hit);
        }

        /** Boards on a back, a bookcase, or boards on brackets. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>(List.of(new Box(0, 0, 8, 16, 2, 16), new Box(0, 7, 8, 16, 9, 16)));
            switch (state.getValue(STYLE)) {
                case 1 -> {
                    out.add(new Box(0, 2, 8, 1, 14, 16));
                    out.add(new Box(15, 2, 8, 16, 14, 16));
                    out.add(new Box(0, 14, 8, 16, 16, 16));
                    out.add(new Box(1, 2, 15, 15, 14, 16));
                }
                case 2 -> {
                    for (double x : new double[] {2, 12.5}) {
                        out.add(new Box(x, 4.5, 13, x + 1.5, 7, 16, IRON));
                        out.add(new Box(x, 5.7, 10, x + 1.5, 7, 13, IRON));
                    }
                }
                default -> out.add(new Box(0, 2, 15, 16, 16, 16));
            }
            return out;
        }

        /** 0 to 2 on the lower board from left to right, 3 to 5 on the upper one. */
        public static int slot(BlockState state, BlockPos pos, Vec3 hit) {
            double[] at = Blocks.unturn(state.getValue(FACING), hit.x - pos.getX(), hit.z - pos.getZ());
            int column = Math.max(0, Math.min(2, (int) (at[0] * 3)));
            return column + (hit.y - pos.getY() > 0.5 ? 3 : 0);
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!(level.getBlockEntity(pos) instanceof StoreEntity store) || !player.mayBuild()) {
                return InteractionResult.PASS;
            }
            ItemStack held = player.getItemInHand(hand);
            int slot = which(state, pos, hit.getLocation());
            ItemStack there = store.items().getItem(slot);
            if (there.isEmpty() ? held.isEmpty() : !held.isEmpty() || hand != InteractionHand.MAIN_HAND) {
                return InteractionResult.PASS;
            }
            if (!level.isClientSide) {
                if (there.isEmpty()) {
                    store.items().setItem(slot, held.copyWithCount(1));
                    if (!player.getAbilities().instabuild) {
                        held.shrink(1);
                    }
                } else {
                    store.items().setItem(slot, ItemStack.EMPTY);
                    player.setItemInHand(hand, there);
                }
                level.playSound(null, pos, there.isEmpty() ? SoundEvents.ITEM_FRAME_ADD_ITEM : SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1, 1);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }

    /** As much room as a chest. */
    public static class Cabinet extends Store {
        public Cabinet(Properties p) {
            super(p);
        }

        @Override
        public int size() {
            return 27;
        }

        /** Two doors, drawers, or doors with glass. */
        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            if (style == 1) {
                out.add(new Box(0, 0, 1, 16, 16, 16));
                for (int y = 1; y < 15; y += 5) {
                    out.add(new Box(1, y, 0, 15, y + 4, 1));
                    out.add(new Box(6.5, y + 1.5, -0.7, 9.5, y + 2.5, 0, IRON));
                }
            } else if (style == 0) {
                out.add(new Box(0, 0, 1, 16, 16, 16));
                out.add(new Box(0.5, 1, 0, 7.75, 15, 1));
                out.add(new Box(8.25, 1, 0, 15.5, 15, 1));
            } else {
                out.add(new Box(0, 0, 15, 16, 16, 16));
                out.add(new Box(0, 0, 1, 1, 16, 15));
                out.add(new Box(15, 0, 1, 16, 16, 15));
                out.add(new Box(1, 0, 1, 15, 1, 15));
                out.add(new Box(1, 15, 1, 15, 16, 15));
                out.add(new Box(1, 7.5, 3, 15, 8.5, 15));
                for (double x : new double[] {0, 8.1}) {
                    out.add(new Box(x, 0, 0, x + 1.5, 16, 1));
                    out.add(new Box(x + 6.4, 0, 0, x + 7.9, 16, 1));
                    out.add(new Box(x + 1.5, 0, 0, x + 6.4, 1.5, 1));
                    out.add(new Box(x + 1.5, 14.5, 0, x + 6.4, 16, 1));
                }
                out.add(new Box(0, 0, 0.5, 16, 16, 0.5, GLASS));
            }
            if (style != 1) {
                out.add(new Box(6.3, 7, -0.7, 7.1, 9.5, 0, IRON));
                out.add(new Box(8.9, 7, -0.7, 9.7, 9.5, 0, IRON));
            }
            return out;
        }

        @Override
        protected InteractionResult click(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            if (!level.isClientSide && level.getBlockEntity(pos) instanceof StoreEntity store) {
                player.openMenu(store);
                level.playSound(null, pos, SoundEvents.BARREL_OPEN, SoundSource.BLOCKS, 0.5F, 1.1F);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
    }
}
