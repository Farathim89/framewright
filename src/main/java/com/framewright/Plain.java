package com.framewright;

import java.util.ArrayList;
import java.util.List;

import com.framewright.Cover.Coverable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.ChainBlock;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SlabBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.SlabType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.phys.BlockHitResult;

/** The everyday shapes of Minecraft: slab, pane, chain, carpet and bookshelf. */
public final class Plain {
    private Plain() {
    }

    /** Two of them make a whole block, which then has one look. */
    public static class Slab extends SlabBlock implements Coverable {
        public Slab(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW);
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return switch (state.getValue(TYPE)) {
                case TOP -> state.setValue(TYPE, SlabType.BOTTOM);
                case BOTTOM -> state.setValue(TYPE, SlabType.TOP);
                case DOUBLE -> null;
            };
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return Cover.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            List<ItemStack> out = Cover.drops(state, params);
            if (state.getValue(TYPE) == SlabType.DOUBLE) {
                out.get(0).grow(1);
            }
            return out;
        }
    }

    /** A thin wall that joins glass panes, iron bars and walls. */
    public static class Pane extends IronBarsBlock implements Coverable, Shaped {
        /** Closed, bars, grid. */
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 2);

        public Pane(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, STYLE);
        }

        /** The one below leaves out sides between panes, but those may look different from each other here. */
        @Override
        public boolean skipRendering(BlockState state, BlockState other, Direction side) {
            return false;
        }

        @Override
        public boolean open(BlockState state, Direction side) {
            return side.getAxis().isHorizontal() && state.getValue(PROPERTY_BY_DIRECTION.get(side));
        }

        private static Box lay(boolean alongX, double from, double to, double y0, double y1, double half) {
            return alongX ? new Box(from, y0, 8 - half, to, y1, 8 + half) : new Box(8 - half, y0, from, 8 + half, y1, to);
        }

        private static void run(List<Box> out, int style, boolean alongX, double from, double to) {
            if (style == 0) {
                out.add(lay(alongX, from, to, 0, 16, 1));
                return;
            }
            out.add(lay(alongX, from, to, 0, 1, 1));
            out.add(lay(alongX, from, to, 15, 16, 1));
            for (double at = 1.5; at < 16; at += 4) {
                if (at >= from && at + 1 <= to) {
                    out.add(lay(alongX, at, at + 1, 1, 15, 0.5));
                }
            }
            if (style == 2) {
                for (double y = 3.5; y < 14; y += 4) {
                    out.add(lay(alongX, from, to, y, y + 1, 0.4));
                }
            }
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>();
            int style = state.getValue(STYLE);
            boolean n = state.getValue(NORTH), e = state.getValue(EAST), s = state.getValue(SOUTH), w = state.getValue(WEST);
            if (e && w) {
                run(out, style, true, 0, 16);
            } else if (n && s) {
                run(out, style, false, 0, 16);
            } else {
                out.add(new Box(7, 0, 7, 9, 16, 9));
            }
            if (w && !e) {
                run(out, style, true, 0, 7);
            }
            if (e && !w) {
                run(out, style, true, 9, 16);
            }
            if (n && !(s && !(e && w))) {
                run(out, style, false, 0, 7);
            }
            if (s && !(n && !(e && w))) {
                run(out, style, false, 9, 16);
            }
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return Cover.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    /** A chain with links, or a plain rod. */
    public static class Chain extends ChainBlock implements Coverable, Shaped {
        public static final IntegerProperty STYLE = IntegerProperty.create("style", 0, 1);

        public Chain(Properties p) {
            super(p);
            registerDefaultState(defaultBlockState().setValue(Cover.GLOW, false).setValue(STYLE, 0));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
            super.createBlockStateDefinition(builder);
            builder.add(Cover.GLOW, STYLE);
        }

        @Override
        public boolean joins() {
            return false;
        }

        /** Given for a chain that hangs, turned to where this one goes. */
        private static Box part(BlockState state, double x0, double y0, double z0, double x1, double y1, double z1) {
            y0 = Math.max(0, y0);
            y1 = Math.min(16, y1);
            return switch (state.getValue(AXIS)) {
                case X -> new Box(y0, x0, z0, y1, x1, z1);
                case Y -> new Box(x0, y0, z0, x1, y1, z1);
                case Z -> new Box(x0, z0, y0, x1, z1, y1);
            };
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            if (state.getValue(STYLE) == 1) {
                return List.of(part(state, 7, 0, 7, 9, 16, 9));
            }
            List<Box> out = new ArrayList<>();
            for (int i = 0; i <= 4; i++) {
                out.add(part(state, 7.5, i * 4 - 0.5, 7.5, 8.5, i * 4 + 0.5, 8.5)); // where two links hold each other
                if (i < 4) {
                    boolean wide = i % 2 == 0;
                    for (double side : new double[] {6.5, 8.5}) {
                        out.add(wide ? part(state, side, i * 4 - 0.5, 7.5, side + 1, i * 4 + 4.5, 8.5) : part(state, 7.5, i * 4 - 0.5, side, 8.5, i * 4 + 4.5, side + 1));
                    }
                }
            }
            return out;
        }

        @Override
        public BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return state.cycle(STYLE);
        }

        @Override
        public InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
            return Cover.use(state, level, pos, player, hand, hit);
        }

        @Override
        public List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
            return Cover.drops(state, params);
        }
    }

    public static class Carpet extends Basic {
        public Carpet(Properties p) {
            super(p);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            return List.of(new Box(0, 0, 0, 16, 1, 16));
        }

        @Override
        public boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
            return !Lights.Glow.free(level.getBlockState(pos.below()));
        }

        @Override
        public BlockState updateShape(BlockState state, Direction side, BlockState other, LevelAccessor level, BlockPos pos, BlockPos otherPos) {
            return state.canSurvive(level, pos) ? state : AIR;
        }

        private static final BlockState AIR = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();
    }

    /** Helps an enchanting table like any bookshelf. */
    public static class Books extends Basic {
        public Books(Properties p) {
            super(p);
        }

        @Override
        public List<Box> boxes(BlockState state, int place) {
            List<Box> out = new ArrayList<>(List.of(new Box(0, 0, 0, 16, 2, 16), new Box(0, 7, 0, 16, 9, 16), new Box(0, 14, 0, 16, 16, 16)));
            for (int y : new int[] {2, 9}) {
                out.add(new Box(1, y, 1, 15, y + 5, 15, BOOKS));
                for (int x : new int[] {0, 15}) {
                    for (int z : new int[] {0, 15}) {
                        out.add(new Box(x, y, z, x + 1, y + 5, z + 1));
                    }
                }
            }
            return out;
        }

        @Override
        public float getEnchantPowerBonus(BlockState state, LevelReader level, BlockPos pos) {
            return 1;
        }
    }
}
