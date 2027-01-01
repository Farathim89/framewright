package com.framewright.client;

import com.framewright.Basic;
import com.framewright.Furniture;
import com.framewright.Market;
import com.framewright.StoreEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/** Draws the items on a shelf. */
final class ShelfRenderer implements BlockEntityRenderer<StoreEntity> {
    private final ItemRenderer items;

    ShelfRenderer(BlockEntityRendererProvider.Context context) {
        items = context.getItemRenderer();
    }

    @Override
    public int getViewDistance() {
        return 32;
    }

    @Override
    public void render(StoreEntity store, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = store.getBlockState();
        if (!(state.getBlock() instanceof Furniture.Store)) {
            return;
        }
        float turn = -state.getValue(Basic.Turned.FACING).getOpposite().toYRot();
        if (state.getBlock() instanceof Market.Stand) {
            stand(store, state, partial, pose, buffers, light, overlay);
            return;
        }
        if (state.getBlock() instanceof Market.Barrel) {
            barrel(store, state, turn, pose, buffers, light, overlay);
            return;
        }
        if (state.getBlock() instanceof Market.Counter) {
            counter(store, turn, pose, buffers, light, overlay);
            return;
        }
        if (!(state.getBlock() instanceof Furniture.Shelf)) {
            return;
        }
        for (int i = 0; i < store.items().getContainerSize(); i++) {
            ItemStack stack = store.items().getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            pose.pushPose();
            pose.translate(0.5, 0, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(turn));
            // from here on the front is to the north and the boards are at the back
            pose.translate((i % 3 - 1) * 0.3, i < 3 ? 0.27 : 0.71, 0.22);
            pose.mulPose(Axis.YP.rotationDegrees(180));
            pose.scale(0.3F, 0.3F, 0.3F);
            items.renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, pose, buffers, store.getLevel(), i);
            pose.popPose();
        }
    }

    /** Lying flat, or standing if it is as thick as a block. */
    private void lay(ItemStack stack, StoreEntity store, float size, PoseStack pose, MultiBufferSource buffers, int light, int overlay, int seed) {
        boolean thick = items.getModel(stack, store.getLevel(), null, seed).isGui3d();
        if (thick) {
            pose.translate(0, size * 0.25F, 0);
        } else {
            pose.translate(0, size / 32, 0);
            pose.mulPose(Axis.XP.rotationDegrees(90));
        }
        pose.scale(size, size, size);
        items.renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, pose, buffers, store.getLevel(), seed);
    }

    private void counter(StoreEntity store, float turn, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        for (int i = 0; i < store.items().getContainerSize(); i++) {
            ItemStack stack = store.items().getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            pose.pushPose();
            pose.translate(0.5, 0.895, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(turn));
            pose.translate(i % 2 == 0 ? -0.23 : 0.23, 0, i < 2 ? -0.22 : 0.22);
            pose.mulPose(Axis.YP.rotationDegrees(180 + i * 37 % 24 - 12));
            lay(stack, store, 0.42F, pose, buffers, light, overlay, i);
            pose.popPose();
        }
    }

    private void stand(StoreEntity store, BlockState state, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        ItemStack stack = store.items().getItem(0);
        if (stack.isEmpty() || store.getLevel() == null) {
            return;
        }
        float time = store.getLevel().getGameTime() % 360 + partial;
        pose.pushPose();
        pose.translate(0.5, Market.Stand.top(state) / 16 + 0.34, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(time));
        pose.scale(0.55F, 0.55F, 0.55F);
        items.renderStatic(stack, ItemDisplayContext.FIXED, light, overlay, pose, buffers, store.getLevel(), 0);
        pose.popPose();
    }

    /** A heap of up to seven, higher the more there is. */
    private void barrel(StoreEntity store, BlockState state, float turn, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (store.top().isEmpty()) {
            return;
        }
        double[] heap = Market.Barrel.heap(state);
        double high = (heap[0] + (heap[1] - heap[0]) * (store.full() - 1) / 7) / 16;
        boolean lies = state.getValue(Market.Barrel.STYLE) == 1;
        pose.pushPose();
        pose.translate(0.5, 0.5, 0.5);
        pose.mulPose(Axis.YP.rotationDegrees(turn));
        if (lies) { // the opening is at the front, which is to the north here
            pose.mulPose(Axis.XP.rotationDegrees(-90));
            high = Math.min(high, 0.8);
        }
        for (int i = 0; i < 7; i++) {
            double round = Math.toRadians(i * 60);
            pose.pushPose();
            pose.translate(i == 6 ? 0 : Math.cos(round) * 0.19, high - 0.5 - (i == 6 ? 0.02 : 0.07 - i * 0.008), i == 6 ? 0 : Math.sin(round) * 0.19);
            pose.mulPose(Axis.YP.rotationDegrees(i * 77));
            lay(store.top(), store, 0.44F, pose, buffers, light, overlay, i);
            pose.popPose();
        }
        pose.popPose();
    }
}
