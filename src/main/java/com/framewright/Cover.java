package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraftforge.common.extensions.IForgeBlock;
import net.minecraftforge.items.ItemHandlerHelper;

/** What every framewright block shares: taking covers, dye, glow, designs and overlays, and giving them back. */
public final class Cover {
    public static final BooleanProperty GLOW = BooleanProperty.create("glow");
    public static final int CHISEL_DESIGNS = 9;
    public static final TagKey<Block> NEVER = TagKey.create(Registries.BLOCK, new ResourceLocation(Framewright.ID, "cannot_cover"));
    private static final Item[][] OVERLAYS = {{}, {Items.WHEAT_SEEDS}, {Items.SNOWBALL}, {Items.WHEAT}, {Items.BROWN_MUSHROOM, Items.RED_MUSHROOM}};

    private Cover() {
    }

    /** A block that can be covered. Defaults suit most of them. */
    public interface Coverable extends EntityBlock, IForgeBlock {
        @Override
        default BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new CoverEntity(pos, state);
        }

        /** Handles a plain hammer click. Returns null when the hammer does nothing here. */
        default BlockState hammer(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit, CoverEntity entity) {
            return null;
        }

        /** The other half of a door or bed, or null. */
        default BlockPos twin(BlockState state, BlockPos pos) {
            return null;
        }

        default boolean dropsItself(BlockState state) {
            return true;
        }

        default boolean takesCover() {
            return true;
        }

        default int designs() {
            return CHISEL_DESIGNS;
        }

        default boolean mayChange(Player player, CoverEntity entity) {
            return true;
        }

        /** Whether connected textures of the blocks around it run on over this one. Not for small things like a lever. */
        default boolean joins() {
            return true;
        }

        /** Which side a click means. Slopes count as tops, or undersides. */
        default Direction side(BlockState state, BlockPos pos, BlockHitResult hit) {
            return hit.getDirection();
        }

        /** Other blocks ask this when they decide whether their texture goes on here. */
        @Override
        default BlockState getAppearance(BlockState state, BlockAndTintGetter level, BlockPos pos, Direction side, BlockState asking, BlockPos from) {
            CoverEntity entity = joins() ? at(level, pos) : null;
            BlockState look = entity == null ? null : entity.look().coverOn(side);
            return look == null ? state : look;
        }

        /** See-through blocks leave out the side that touches a whole block which looks the same there. */
        @Override
        default boolean hidesNeighborFace(BlockGetter level, BlockPos pos, BlockState state, BlockState other, Direction side) {
            if (!(this instanceof Blocks.Cube) || state.getValue(Blocks.Cube.SHAPE) != 0) {
                return false;
            }
            CoverEntity entity = at(level, pos);
            return entity != null && entity.look().coverOn(side) == other;
        }

        @Override
        default SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, Entity entity) {
            CoverEntity cover = at(level, pos);
            return cover == null || cover.cover() == null ? state.getSoundType() : cover.cover().getSoundType();
        }

        /** The state after the cover changed, for blocks whose state depends on it. */
        default BlockState covered(BlockState state, CoverEntity entity) {
            return state;
        }
    }

    public static int light(BlockState state) {
        return state.hasProperty(Lights.LIT) && state.getValue(Lights.LIT) ? 15 : state.getBlock() instanceof Blocks.Torch ? 14 : state.hasProperty(GLOW) && state.getValue(GLOW) ? 15 : 0;
    }

    public static CoverEntity at(BlockGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof CoverEntity entity ? entity : null;
    }

    public static InteractionResult use(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, BlockHitResult hit) {
        ItemStack held = player.getItemInHand(hand);
        CoverEntity entity = at(level, pos);
        if (held.isEmpty() || entity == null || !player.mayBuild() || !(state.getBlock() instanceof Coverable block)) {
            return InteractionResult.PASS;
        }
        boolean hammer = held.is(Framewright.HAMMER.get());
        boolean chisel = held.is(Framewright.CHISEL.get());
        boolean stencil = held.is(Framewright.STENCIL.get());
        if ((hammer || chisel || stencil) && !block.mayChange(player, entity)) {
            return InteractionResult.FAIL;
        }
        if (hammer) {
            return hammer(block, state, level, pos, player, hand, hit, entity, held);
        }
        if (stencil) {
            return StencilItem.use(block, state, level, pos, player, hand, entity, held);
        }
        if (chisel) {
            if (hand == InteractionHand.MAIN_HAND && block.takesCover() && !player.getOffhandItem().isEmpty()) {
                InteractionResult done = side(block, state, level, pos, player, hit, entity, held, player.getOffhandItem());
                if (done != InteractionResult.PASS) {
                    return done;
                }
            }
            if (block instanceof Flags.Pictured && !player.isShiftKeyDown()) {
                if (level.isClientSide) {
                    net.minecraftforge.fml.DistExecutor.unsafeRunWhenOn(net.minecraftforge.api.distmarker.Dist.CLIENT, () -> () -> com.framewright.client.PictureScreen.open(entity));
                }
                return InteractionResult.sidedSuccess(level.isClientSide);
            }
            if (!level.isClientSide) {
                int count = block.designs() + 1;
                entity.setDesign(Math.floorMod(entity.look().design() + (player.isShiftKeyDown() && !(block instanceof Flags.Pictured) ? -1 : 1), count));
                finish(block, state, level, pos, entity);
                wear(held, player, hand);
                sound(level, pos, SoundType.WOOD);
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return add(block, state, level, pos, player, hand, hit, entity, held);
    }

    /** The chisel puts what is in the other hand on the clicked side only. */
    private static InteractionResult side(Coverable block, BlockState state, Level level, BlockPos pos, Player player,
            BlockHitResult hit, CoverEntity entity, ItemStack held, ItemStack other) {
        Direction way = block.side(state, pos, hit);
        CoverEntity.Side now = entity.look().side(way);
        DyeColor dye = other.getItem() instanceof BlockItem ? null : DyeColor.getColor(other);
        BlockState cover = null;
        if (dye == null && other.getItem() instanceof BlockItem item) {
            cover = item.getBlock().getStateForPlacement(new BlockPlaceContext(player, InteractionHand.OFF_HAND, other, hit));
            cover = cover == null ? item.getBlock().defaultBlockState() : cover;
        }
        if (dye == null && (cover == null || !canCover(cover))) {
            return InteractionResult.PASS;
        }
        if (dye != null ? now.dye() == dye.getId() : cover == now.cover()) {
            return InteractionResult.CONSUME;
        }
        if (!level.isClientSide) {
            if (dye != null) {
                giveBack(level, player, dye(now.dye()));
                entity.setSideDye(way, dye.getId());
            } else {
                giveBack(level, player, entity.sideItem(way).copy());
                entity.setSide(way, cover, other);
            }
            if (!player.getAbilities().instabuild) {
                other.shrink(1);
            }
            finish(block, state, level, pos, entity);
            wear(held, player, InteractionHand.MAIN_HAND);
            sound(level, pos, cover == null ? SoundType.WOOD : cover.getSoundType());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Puts a plant in a pot or glass in a window; an empty sneaking hand takes it out of the window again. */
    static InteractionResult insert(BlockState state, Level level, BlockPos pos, Player player, InteractionHand hand, Predicate<BlockState> fits) {
        CoverEntity entity = at(level, pos);
        ItemStack held = player.getItemInHand(hand);
        if (entity == null || !player.mayBuild()) {
            return InteractionResult.PASS;
        }
        if (entity.look().insert() == null && held.getItem() instanceof BlockItem item && fits.test(item.getBlock().defaultBlockState())) {
            if (!level.isClientSide) {
                entity.setInsert(item.getBlock().defaultBlockState(), held);
                if (!player.getAbilities().instabuild) {
                    held.shrink(1);
                }
                sound(level, pos, item.getBlock().defaultBlockState().getSoundType());
            }
            return InteractionResult.sidedSuccess(level.isClientSide);
        }
        return InteractionResult.PASS;
    }

    private static InteractionResult hammer(Coverable block, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit, CoverEntity entity, ItemStack held) {
        if (level.isClientSide) {
            return InteractionResult.SUCCESS;
        }
        if (player.isShiftKeyDown()) {
            ItemStack back = strip(block, state, level, pos, entity, block.side(state, pos, hit));
            if (back == null) {
                return InteractionResult.CONSUME;
            }
            if (!player.getAbilities().instabuild && !back.isEmpty()) {
                ItemHandlerHelper.giveItemToPlayer(player, back);
            }
        } else {
            BlockState next = block.hammer(state, level, pos, player, hit, entity);
            if (next == null) {
                return InteractionResult.CONSUME;
            }
            if (next != state) {
                level.setBlock(pos, next, Block.UPDATE_ALL);
            }
        }
        wear(held, player, hand);
        sound(level, pos, SoundType.WOOD);
        return InteractionResult.CONSUME;
    }

    private static InteractionResult add(Coverable block, BlockState state, Level level, BlockPos pos, Player player,
            InteractionHand hand, BlockHitResult hit, CoverEntity entity, ItemStack held) {
        Runnable change = null;
        DyeColor dye = DyeColor.getColor(held);
        int overlay = overlay(held);
        if (dye != null) {
            if (entity.look().dye() != dye.getId() && !(held.getItem() instanceof BlockItem)) {
                change = () -> {
                    giveBack(level, player, dye(entity));
                    entity.setDye(dye.getId());
                };
            }
        } else if (held.is(Items.GLOWSTONE_DUST)) {
            if (state.hasProperty(GLOW) && !state.getValue(GLOW)) {
                change = () -> glow(block, level, pos, true);
            }
        } else if (overlay > 0 && block.takesCover() && entity.look().cover() != null) {
            if (entity.look().overlay() == 0) {
                change = () -> entity.setOverlay(overlay);
            }
        }
        if (change == null && block.takesCover() && entity.cover() == null && held.getItem() instanceof BlockItem item) {
            BlockState cover = item.getBlock().getStateForPlacement(new BlockPlaceContext(player, hand, held, hit));
            cover = cover == null ? item.getBlock().defaultBlockState() : cover;
            if (canCover(cover)) {
                BlockState chosen = cover;
                ItemStack one = held.copyWithCount(1);
                change = () -> entity.setCover(chosen, one);
            }
        }
        if (change == null || !block.mayChange(player, entity)) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide) {
            change.run();
            if (!player.getAbilities().instabuild) {
                held.shrink(1);
            }
            finish(block, level.getBlockState(pos), level, pos, entity);
            sound(level, pos, entity.cover() == null ? SoundType.WOOD : entity.cover().getSoundType());
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    /** Whole blocks with a normal model and no data of their own, from any mod. */
    public static boolean canCover(BlockState state) {
        return !state.isAir() && !(state.getBlock() instanceof Coverable) && !state.hasBlockEntity() && !state.is(NEVER)
            && state.getRenderShape() == RenderShape.MODEL
            && !state.getCollisionShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO).isEmpty() // vines count as full otherwise
            && Block.isShapeFullBlock(state.getShape(EmptyBlockGetter.INSTANCE, BlockPos.ZERO));
    }

    /** Takes off the last thing added. Returns what to hand back, or null when nothing was left. */
    private static ItemStack strip(Coverable block, BlockState state, Level level, BlockPos pos, CoverEntity entity, Direction way) {
        CoverEntity.Look look = entity.look();
        ItemStack back;
        if (look.side(way).dye() >= 0) { // the clicked side first
            back = dye(look.side(way).dye());
            entity.setSideDye(way, -1);
        } else if (look.side(way).cover() != null) {
            back = entity.sideItem(way).copy();
            entity.setSide(way, null, ItemStack.EMPTY);
        } else if (look.picture() > 0) {
            back = ItemStack.EMPTY;
            entity.setPicture(0, 15);
        } else if (look.insert() != null && (block instanceof Panels.Window || block instanceof Park.Planter)) {
            back = entity.insertItem().copy();
            entity.setInsert(null, ItemStack.EMPTY);
        } else if (look.overlay() > 0) {
            back = new ItemStack(OVERLAYS[Math.min(look.overlay(), OVERLAYS.length - 1)][0]);
            entity.setOverlay(0);
        } else if (look.design() > 0) {
            back = ItemStack.EMPTY;
            entity.setDesign(0);
        } else if (look.dye() >= 0) {
            back = dye(entity);
            entity.setDye(-1);
        } else if (state.hasProperty(GLOW) && state.getValue(GLOW)) {
            back = new ItemStack(Items.GLOWSTONE_DUST);
            glow(block, level, pos, false);
        } else if (entity.cover() != null) {
            back = entity.coverItem().copy();
            entity.setCover(null, ItemStack.EMPTY);
        } else {
            return null;
        }
        finish(block, level.getBlockState(pos), level, pos, entity);
        return back;
    }

    static void glow(Coverable block, Level level, BlockPos pos, boolean on) {
        BlockState state = level.getBlockState(pos);
        BlockPos twin = block.twin(state, pos);
        level.setBlock(pos, state.setValue(GLOW, on), Block.UPDATE_ALL);
        if (twin != null && level.getBlockState(twin).is(state.getBlock())) {
            level.setBlock(twin, level.getBlockState(twin).setValue(GLOW, on), Block.UPDATE_ALL);
        }
    }

    static void finish(Coverable block, BlockState state, Level level, BlockPos pos, CoverEntity entity) {
        BlockState fitting = block.covered(state, entity);
        if (fitting != state) {
            level.setBlock(pos, fitting, Block.UPDATE_ALL);
        }
        BlockPos twin = block.twin(state, pos);
        if (twin != null && level.getBlockState(twin).is(state.getBlock()) && at(level, twin) != null) {
            at(level, twin).copyLook(entity);
        }
    }

    private static int overlay(ItemStack held) {
        for (int i = 1; i < OVERLAYS.length; i++) {
            for (Item item : OVERLAYS[i]) {
                if (held.is(item)) {
                    return i;
                }
            }
        }
        return 0;
    }

    private static ItemStack dye(CoverEntity entity) {
        return dye(entity.look().dye());
    }

    private static ItemStack dye(int id) {
        return id < 0 ? ItemStack.EMPTY : new ItemStack(DyeItem.byColor(DyeColor.byId(id)));
    }

    public static void giveBack(Level level, Player player, ItemStack stack) {
        if (!stack.isEmpty() && !player.getAbilities().instabuild) {
            ItemHandlerHelper.giveItemToPlayer(player, stack);
        }
    }

    public static void wear(ItemStack tool, Player player, InteractionHand hand) {
        tool.hurtAndBreak(1, player, p -> p.broadcastBreakEvent(hand));
    }

    public static void sound(Level level, BlockPos pos, SoundType type) {
        level.playSound(null, pos, type.getPlaceSound(), SoundSource.BLOCKS, (type.getVolume() + 1) / 2, type.getPitch() * 0.8F);
    }

    public static void say(Player player, String key) {
        player.displayClientMessage(Component.translatable("message.framewright." + key), true);
    }

    public static <T extends Comparable<T>> BlockState next(BlockState state, Property<T> property) {
        return state.cycle(property);
    }

    /** The block itself and everything that was put on it. */
    public static List<ItemStack> drops(BlockState state, LootParams.Builder params) {
        List<ItemStack> out = new ArrayList<>();
        if (!((Coverable) state.getBlock()).dropsItself(state)) {
            return out;
        }
        out.add(new ItemStack(state.getBlock()));
        if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof CoverEntity entity) {
            out.addAll(extras(state, entity));
        }
        return out;
    }

    /** Everything that was added to a block. */
    public static List<ItemStack> extras(BlockState state, CoverEntity entity) {
        List<ItemStack> out = looks(state, entity);
        if (!entity.insertItem().isEmpty()) {
            out.add(entity.insertItem().copy());
        }
        return out;
    }

    /** What its looks are made of: covers, dyes, overlay and glow. */
    static List<ItemStack> looks(BlockState state, CoverEntity entity) {
        List<ItemStack> out = new ArrayList<>();
        out.add(entity.coverItem().copy());
        for (Direction way : Direction.values()) {
            out.add(entity.sideItem(way).copy());
            out.add(dye(entity.look().side(way).dye()));
        }
        out.add(dye(entity));
        int overlay = entity.look().overlay();
        if (overlay > 0 && overlay < OVERLAYS.length) {
            out.add(new ItemStack(OVERLAYS[overlay][0]));
        }
        if (state.hasProperty(GLOW) && state.getValue(GLOW)) {
            out.add(new ItemStack(Items.GLOWSTONE_DUST));
        }
        out.removeIf(ItemStack::isEmpty);
        return out;
    }

    static void click(Level level, BlockPos pos, boolean on) {
        level.playSound(null, pos, on ? SoundEvents.WOODEN_DOOR_OPEN : SoundEvents.WOODEN_DOOR_CLOSE, SoundSource.BLOCKS, 1.0F, 0.8F);
    }
}
