package com.framewright.client;

import org.joml.Matrix3f;
import org.joml.Matrix4f;

import com.framewright.Hoists;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

/** Draws the chain of a drawbridge: two strips that cross, from the ring to the end of the bridge. */
final class ChainRenderer implements BlockEntityRenderer<Hoists.ChainEntity> {
    private static final ResourceLocation CHAIN = new ResourceLocation("textures/block/chain.png");
    private static final ResourceLocation ROPE = new ResourceLocation("framewright", "textures/block/part/rope.png");
    private static final float HALF = 1.5F / 16;

    ChainRenderer(BlockEntityRendererProvider.Context context) {
    }

    @Override
    public int getViewDistance() {
        return 96;
    }

    @Override
    public void render(Hoists.ChainEntity entity, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        if (entity.getLevel() == null) {
            return;
        }
        Vec3 end = entity.end();
        if (end == null) {
            return;
        }
        BlockPos pos = entity.getBlockPos();
        Vec3 from = Hoists.BridgeChain.start(pos, entity.getBlockState()).subtract(Vec3.atLowerCornerOf(pos));
        Vec3 to = end.subtract(Vec3.atLowerCornerOf(pos));
        Vec3 way = to.subtract(from);
        double length = way.length();
        if (length < 0.05) {
            return;
        }
        way = way.scale(1 / length);
        Vec3 flat = way.cross(new Vec3(0, 1, 0));
        flat = flat.lengthSqr() < 1e-4 ? new Vec3(1, 0, 0) : flat.normalize();
        Vec3 other = way.cross(flat).normalize();
        // the two strips stand at an angle to the ground, so that one sees links from every side
        Vec3[] across = {flat.add(other).normalize().scale(HALF), flat.subtract(other).normalize().scale(HALF)};
        boolean rope = entity.getBlockState().getValue(Hoists.BridgeChain.STYLE) == 1;
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(rope ? ROPE : CHAIN));
        int pieces = (int) Math.ceil(length);
        for (int i = 0; i < pieces; i++) {
            double stop = Math.min(length, i + 1);
            Vec3 a = from.add(way.scale(i));
            Vec3 b = from.add(way.scale(stop));
            Vec3 mid = a.add(b).scale(0.5);
            BlockPos at = pos.offset((int) Math.floor(mid.x), (int) Math.floor(mid.y), (int) Math.floor(mid.z));
            int here = entity.getLevel().getBlockState(at).isSolidRender(entity.getLevel(), at) ? light : LevelRenderer.getLightColor(entity.getLevel(), at);
            here = LightTexture.pack(Math.max(LightTexture.block(here), LightTexture.block(light)), Math.max(LightTexture.sky(here), LightTexture.sky(light)));
            for (int s = 0; s < 2; s++) {
                float u = s * 3 / 16F;
                strip(out, pose.last(), a, b, across[s], u, u + 3 / 16F, (float) (stop - i), here);
            }
        }
    }

    private static void strip(VertexConsumer out, PoseStack.Pose pose, Vec3 a, Vec3 b, Vec3 across, float u0, float u1, float v1, int light) {
        corner(out, pose, a.subtract(across), u0, 0, light);
        corner(out, pose, a.add(across), u1, 0, light);
        corner(out, pose, b.add(across), u1, v1, light);
        corner(out, pose, b.subtract(across), u0, v1, light);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose pose, Vec3 p, float u, float v, int light) {
        Matrix4f at = pose.pose();
        Matrix3f turn = pose.normal();
        out.vertex(at, (float) p.x, (float) p.y, (float) p.z).color(255, 255, 255, 255).uv(u, v).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(turn, 0, 1, 0).endVertex();
    }

    /** The bridge can be in sight when the ring is not. */
    @Override
    public boolean shouldRenderOffScreen(Hoists.ChainEntity entity) {
        return true;
    }
}
