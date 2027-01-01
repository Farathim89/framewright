package com.framewright.client;

import java.util.List;

import com.framewright.Cover;
import com.framewright.Shaped;
import com.framewright.SignEntity;
import com.framewright.Signs;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

import net.minecraft.client.gui.Font;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.block.state.BlockState;

/** Writes the text on a sign, as large as fits. */
final class SignRenderer implements BlockEntityRenderer<SignEntity> {
    private static final float BIGGEST = 1 / 40F;

    private final Font font;

    SignRenderer(BlockEntityRendererProvider.Context context) {
        font = context.getFont();
    }

    @Override
    public void render(SignEntity sign, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = sign.getBlockState();
        if (!(state.getBlock() instanceof Signs block) || sign.getLevel() == null) {
            return;
        }
        Shaped.Box board = block.board(state, block.around(sign.getLevel(), sign.getBlockPos(), state));
        boolean glow = state.getValue(Cover.GLOW);
        for (boolean back : new boolean[] {false, true}) {
            List<String> lines = sign.text(back);
            int first = 0;
            int last = lines.size();
            while (last > 0 && lines.get(last - 1).isBlank()) {
                last--;
            }
            while (first < last && lines.get(first).isBlank()) {
                first++;
            }
            if (first == last) {
                continue;
            }
            int widest = 1;
            for (String line : lines.subList(first, last)) {
                widest = Math.max(widest, font.width(line));
            }
            int count = last - first;
            float wide = (float) (board.x1() - board.x0() - 1.5) / 16;
            float tall = (float) (board.y1() - board.y0() - 1) / 16;
            float scale = Math.min(BIGGEST, Math.min(wide / widest, tall / (count * 10 - 1)));
            pose.pushPose();
            pose.translate(0.5, (board.y0() + board.y1()) / 32, 0.5);
            pose.mulPose(Axis.YP.rotationDegrees(-22.5F * state.getValue(Signs.ROTATION) + (back ? 180 : 0)));
            pose.translate(0, 0, (back ? 8 - board.z0() : board.z1() - 8) / 16 + 0.002);
            pose.scale(scale, -scale, scale);
            DyeColor ink = sign.ink(back);
            for (int i = 0; i < count; i++) {
                String line = lines.get(first + i);
                float x = -font.width(line) / 2F;
                float y = i * 10 - (count * 10 - 2) / 2F;
                if (glow) {
                    int around = ink == DyeColor.BLACK ? 0xFFF0EBCC : 0xFF000000;
                    font.drawInBatch8xOutline(Component.literal(line).getVisualOrderText(), x, y, 0xFF000000 | ink.getTextColor(), around, pose.last().pose(), buffers, LightTexture.FULL_BRIGHT);
                } else {
                    font.drawInBatch(line, x, y, 0xFF000000 | ink.getTextColor(), false, pose.last().pose(), buffers, Font.DisplayMode.POLYGON_OFFSET, 0, light);
                }
            }
            pose.popPose();
        }
    }
}
