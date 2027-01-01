package com.framewright.compat;

import java.util.ArrayList;
import java.util.List;

import com.framewright.Bridge;
import com.framewright.Blocks;
import com.framewright.Cover;
import com.framewright.CoverEntity;
import com.framewright.Lights;
import com.framewright.Railing;
import com.ldtteam.structurize.placement.IPlacementContext;
import com.ldtteam.structurize.placement.handlers.placement.IPlacementHandler;
import com.ldtteam.structurize.placement.handlers.placement.PlacementHandlers;
import com.ldtteam.structurize.util.RotationMirror;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Tuple;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

/** Lets Structurize and MineColonies builders place these blocks with their covers, and ask for the covers too. */
public final class StructurizeCompat implements IPlacementHandler {
    private static final BlockState AIR = net.minecraft.world.level.block.Blocks.AIR.defaultBlockState();

    private StructurizeCompat() {
    }

    public static void register() {
        PlacementHandlers.add(new StructurizeCompat());
    }

    private IPlacementHandler usual(Level level, BlockPos pos, BlockState state) {
        for (IPlacementHandler handler : PlacementHandlers.handlers) {
            if (handler != this && handler.canHandle(level, pos, state)) {
                return handler;
            }
        }
        throw new IllegalStateException("Structurize has no general handler");
    }

    @Override
    public boolean canHandle(Level level, BlockPos pos, BlockState state) {
        return state.getBlock() instanceof Cover.Coverable || state.getBlock() instanceof Lights.Glow;
    }

    @Override
    public ActionProcessingResult handle(Level level, BlockPos pos, BlockState state, CompoundTag tag, IPlacementContext context) {
        if (state.getBlock() instanceof Lights.Glow) { // lamps bring their own
            return usual(level, pos, AIR).handle(level, pos, AIR, null, context);
        }
        RotationMirror turn = context.getRotationMirror().getRotationMirror();
        CompoundTag data = tag;
        if (tag != null) {
            data = tag.copy();
            data.remove("place"); // big doors work that out themselves
            data.putInt("corners", turnCorners(tag.getInt("corners"), turn));
            data.put("sides", turnSides(tag.getCompound("sides"), turn));
        }
        ActionProcessingResult result = usual(level, pos, state).handle(level, pos, state, data, context);
        keepForm(level, pos, state);
        BlockPos twin = ((Cover.Coverable) state.getBlock()).twin(state, pos);
        if (result == ActionProcessingResult.SUCCESS && data != null && twin != null && Cover.at(level, pos) != null) {
            PlacementHandlers.handleTileEntityPlacement(data, level, pos, turn); // the usual door and bed handlers leave the data out
            if (Cover.at(level, twin) != null) {
                Cover.at(level, twin).copyLook(Cover.at(level, pos));
            }
        }
        return result;
    }

    /** Fences and the like are placed anew by the usual handler so that they join, which makes them forget their style. */
    private static void keepForm(Level level, BlockPos pos, BlockState plan) {
        BlockState now = level.getBlockState(pos);
        if (!now.is(plan.getBlock())) {
            return;
        }
        BlockState right = now;
        for (Property<?> property : plan.getProperties()) {
            if (property == Cover.GLOW || property.getName().equals("style")) {
                right = same(right, plan, property);
            }
        }
        if (right != now) {
            level.setBlock(pos, right, net.minecraft.world.level.block.Block.UPDATE_ALL);
        }
    }

    private static <T extends Comparable<T>> BlockState same(BlockState state, BlockState from, Property<T> property) {
        return state.setValue(property, from.getValue(property));
    }

    private static CompoundTag turnSides(CompoundTag sides, RotationMirror turn) {
        CompoundTag out = new CompoundTag();
        for (Direction way : Direction.values()) {
            if (sides.contains(way.getName())) {
                BlockPos to = turn.applyToPos(BlockPos.ZERO.relative(way));
                out.put(Direction.getNearest(to.getX(), to.getY(), to.getZ()).getName(), sides.getCompound(way.getName()));
            }
        }
        return out;
    }

    private static int turnCorners(int corners, RotationMirror turn) {
        int out = 0;
        for (int i = 0; i < 4; i++) {
            BlockPos to = turn.applyToPos(new BlockPos((i & 1) == 0 ? -1 : 1, 0, i < 2 ? -1 : 1));
            out |= (corners >> i * 4 & 15) << ((to.getX() > 0 ? 1 : 0) + (to.getZ() > 0 ? 2 : 0)) * 4;
        }
        return out;
    }

    @Override
    public List<ItemStack> getRequiredItems(Level level, BlockPos pos, BlockState state, CompoundTag tag, IPlacementContext context) {
        if (state.getBlock() instanceof Lights.Glow) {
            return List.of();
        }
        List<ItemStack> items = new ArrayList<>(usual(level, pos, state).getRequiredItems(level, pos, state, tag, context));
        if (state.getBlock() instanceof Railing && !items.isEmpty()) { // one for every edge
            items.set(0, items.get(0).copyWithCount(Math.max(1, (int) state.getValues().entrySet().stream()
                .filter(v -> net.minecraft.world.level.block.PipeBlock.PROPERTY_BY_DIRECTION.containsValue(v.getKey()) && v.getValue() == Boolean.TRUE).count())));
        }
        if (tag != null && !items.isEmpty()) {
            CoverEntity entity = new CoverEntity(pos, state);
            entity.load(tag);
            items.addAll(Cover.extras(state, entity));
        }
        return items;
    }

    @Override
    public boolean doesWorldStateMatchBlueprintState(BlockState world, BlockState plan, Tuple<BlockEntity, CompoundTag> data, IPlacementContext context) {
        if (plan.getBlock() instanceof Lights.Glow) {
            return world.isAir() || world.getBlock() instanceof Lights.Glow;
        }
        if (world.hasProperty(Lights.MODE) && plan.hasProperty(Lights.MODE)) { // whether a lamp is on right now does not matter
            world = world.setValue(Lights.LIT, plan.getValue(Lights.LIT));
        }
        if (world.hasProperty(Bridge.WATERLOGGED) && plan.hasProperty(Bridge.WATERLOGGED)) { // a bridge that was drawn on dry land may stand in water
            world = world.setValue(Bridge.WATERLOGGED, plan.getValue(Bridge.WATERLOGGED));
        }
        if (world.is(plan.getBlock()) && world.hasProperty(com.framewright.Mills.Turner.RUNNING)) { // a mill may be stopped
            world = world.setValue(com.framewright.Mills.Turner.RUNNING, plan.getValue(com.framewright.Mills.Turner.RUNNING)).setValue(com.framewright.Mills.Turner.POWERED, plan.getValue(com.framewright.Mills.Turner.POWERED));
        }
        for (Property<?> powered : List.of(com.framewright.Park.Fountain.POWERED)) { // so may a fountain or a bell have a signal or not
            if (world.is(plan.getBlock()) && world.hasProperty(powered) && (world.getBlock() instanceof com.framewright.Park.Fountain || world.getBlock() instanceof com.framewright.Clocks.Bell)) {
                world = same(world, plan, powered);
            }
        }
        if (!world.equals(plan)) {
            return false;
        }
        if (data == null || data.getB() == null || !(data.getA() instanceof CoverEntity now)) {
            return true;
        }
        CoverEntity wanted = new CoverEntity(now.getBlockPos(), plan);
        wanted.load(data.getB());
        return now.look().cover() == wanted.look().cover() && now.look().dye() == wanted.look().dye() && now.look().picture() == wanted.look().picture() && now.look().sides().equals(wanted.look().sides());
    }
}
