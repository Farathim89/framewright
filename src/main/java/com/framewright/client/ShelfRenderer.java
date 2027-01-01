package com.framewright.client;

import com.framewright.Basic;
import com.framewright.Furniture;
import com.framewright.StoreEntity;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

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
        if (!(store.getBlockState().getBlock() instanceof Furniture.Shelf)) {
            return;
        }
        float turn = -store.getBlockState().getValue(Basic.Turned.FACING).getOpposite().toYRot();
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
}
