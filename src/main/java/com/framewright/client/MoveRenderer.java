package com.framewright.client;

import java.util.ArrayList;
import java.util.List;

import org.joml.Matrix3f;
import org.joml.Matrix4f;
import org.joml.Quaternionf;

import com.framewright.CoverEntity;
import com.framewright.Moving;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraftforge.client.model.data.ModelData;

/** Draws what turns or waves. The faces come from {@link CoverModel}, so that they can look like any block. */
final class MoveRenderer<E extends Moving.Entity> implements BlockEntityRenderer<E> {
    /** A tiny step between neighbours that lie across each other, or they flicker. */
    private static final float APART = 0.003F;

    MoveRenderer(BlockEntityRendererProvider.Context context) {
    }

    /** A windmill is seen from far away. */
    @Override
    public int getViewDistance() {
        return 192;
    }

    @Override
    public boolean shouldRenderOffScreen(E entity) {
        return true;
    }

    @Override
    public void render(E entity, float partial, PoseStack pose, MultiBufferSource buffers, int light, int overlay) {
        BlockState state = entity.getBlockState();
        if (entity.getLevel() == null || !(state.getBlock() instanceof Moving block)) {
            return;
        }
        double time = entity.time(partial) + Math.floorMod(entity.getBlockPos().asLong() * 31, 97L);
        List<Layer> parts = layers(entity, state, Moving.PART);
        if (block.clothWears()) {
            part(entity, block, state, parts, time, pose, buffers, light);
            if (entity.look().picture() > 0 && block.spot(state) != null) {
                picture(entity, block, state, block.spot(state), time, pose, buffers, light);
            }
            return;
        }
        Direction front = block.front(state);
        double middle = block.turn(entity, state, partial, true);
        double own = block.turn(entity, state, partial, false);
        float still = Double.isNaN(own) ? (float) Math.toRadians(entity.angle(block, partial)) : 0;
        float pivot = (float) block.pivot(state) / 16;
        int copies = block.copies(state);
        for (int i = -1; i < copies; i++) {
            float angle = Double.isNaN(own) ? still : (float) Math.toRadians(i < 0 ? middle : own);
            pose.pushPose();
            pose.translate(0.5F, pivot, 0.5F);
            pose.mulPose(new Quaternionf().rotateAxis(angle + (float) (Math.max(0, i) * 2 * Math.PI / copies), front.getStepX(), 0, front.getStepZ()));
            float aside = (i & 1) * APART;
            pose.translate(-0.5F + front.getStepX() * aside, -pivot, -0.5F + front.getStepZ() * aside);
            part(entity, block, state, i < 0 ? layers(entity, state, Moving.MIDDLE) : parts, -1, pose, buffers, light);
            pose.popPose();
        }
    }

    private record Layer(RenderType sheet, List<BakedQuad> quads) {
    }

    /** All faces of one part, once for all its copies. */
    private static List<Layer> layers(Moving.Entity entity, BlockState state, int place) {
        ModelData data = ModelData.builder().with(CoverEntity.LOOK, entity.look().at(place)).build();
        BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(state);
        RandomSource random = RandomSource.create(42);
        List<Layer> out = new ArrayList<>();
        for (RenderType layer : model.getRenderTypes(state, random, data)) {
            List<BakedQuad> quads = new ArrayList<>(model.getQuads(state, null, random, data, layer));
            for (Direction side : Direction.values()) {
                quads.addAll(model.getQuads(state, side, random, data, layer));
            }
            if (!quads.isEmpty()) {
                out.add(new Layer(layer == RenderType.translucent() ? Sheets.translucentCullBlockSheet() : Sheets.cutoutBlockSheet(), quads));
            }
        }
        return out;
    }

    private static void part(Moving.Entity entity, Moving block, BlockState state, List<Layer> layers, double time, PoseStack pose, MultiBufferSource buffers, int light) {
        for (Layer layer : layers) {
            VertexConsumer out = buffers.getBuffer(layer.sheet());
            for (BakedQuad quad : layer.quads()) {
                int rgb = quad.isTinted() ? Minecraft.getInstance().getBlockColors().getColor(state, entity.getLevel(), entity.getBlockPos(), quad.getTintIndex()) : -1;
                draw(out, pose.last(), quad, rgb, block, state, time, light);
            }
        }
    }

    private static final int ACROSS = 12;
    private static final int DOWN = 6;

    /** Painted on both sides of the cloth, a little above it, and more from far away, where the two would flicker. */
    private static void picture(Moving.Entity entity, Moving block, BlockState state, Moving.Spot spot, double time, PoseStack pose, MultiBufferSource buffers, int light) {
        List<String> names = com.framewright.Flags.Pictured.PICTURES;
        net.minecraft.client.renderer.texture.TextureAtlasSprite sprite = CoverModel.sprite("picture/" + names.get(Math.min(entity.look().picture(), names.size()) - 1));
        VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
        float[] ink = net.minecraft.world.item.DyeColor.byId(entity.look().ink()).getTextureDiffuseColors();
        Vec3 eye = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition();
        double above = 0.016 + 0.0007 * Math.sqrt(entity.getBlockPos().distToCenterSqr(eye.x, eye.y, eye.z));
        Vec3 normal = Shapes3d.turn(new Vec3[] {spot.alongX() ? new Vec3(0.5, 0, 0) : new Vec3(1, 0, 0.5)}, block.front(state), false)[0].subtract(0.5, 0, 0.5).scale(2);
        int wide = spot.alongX() ? 2 : ACROSS;
        int tall = spot.alongX() ? ACROSS : DOWN;
        for (int i = 0; i < wide; i++) {
            for (int j = 0; j < tall; j++) {
                double[][] at = {{i, j}, {i, j + 1}, {i + 1, j + 1}, {i + 1, j}};
                for (int back = 0; back < 2; back++) {
                    for (int k = 0; k < 4; k++) {
                        double[] uv = at[back == 0 ? k : 3 - k];
                        double u = uv[0] / wide;
                        double v = uv[1] / tall;
                        double side = (u - 0.5) * spot.size();
                        // the left of the picture is at the pole, or at the left of the one who looks at a banner
                        Vec3 flat = spot.alongX() ? new Vec3(spot.x() - side, spot.y() + (0.5 - v) * spot.size(), spot.z())
                            : new Vec3(spot.x(), spot.y() + (0.5 - v) * spot.size(), spot.z() - side);
                        Vec3 from = Shapes3d.turn(new Vec3[] {flat.scale(1 / 16.0)}, block.front(state), false)[0];
                        Vec3 to = block.wave(state, from, time).add(normal.scale(back == 0 ? above : -above));
                        float shade = block.shade(state, from, time);
                        out.vertex(pose.last().pose(), (float) to.x, (float) to.y, (float) to.z).color(ink[0] * shade, ink[1] * shade, ink[2] * shade, 1)
                            .uv(sprite.getU(u * 16), sprite.getV(v * 16)).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light).normal(pose.last().normal(), 0, 1, 0).endVertex();
                    }
                }
            }
        }
    }

    private static void draw(VertexConsumer out, PoseStack.Pose pose, BakedQuad quad, int rgb, Moving block, BlockState state, double time, int light) {
        Matrix4f at = pose.pose();
        Matrix3f turn = pose.normal();
        int[] data = quad.getVertices();
        int step = data.length / 4;
        boolean waves = time >= 0;
        for (int i = 0; i < 4; i++) {
            int o = i * step;
            float x = Float.intBitsToFloat(data[o]);
            float y = Float.intBitsToFloat(data[o + 1]);
            float z = Float.intBitsToFloat(data[o + 2]);
            float shade = 1;
            if (waves) {
                Vec3 from = new Vec3(x, y, z);
                Vec3 to = block.wave(state, from, time);
                shade = block.shade(state, from, time);
                x = (float) to.x;
                y = (float) to.y;
                z = (float) to.z;
            }
            Direction way = waves ? Direction.UP : quad.getDirection();
            out.vertex(at, x, y, z).color((rgb >> 16 & 255) / 255F * shade, (rgb >> 8 & 255) / 255F * shade, (rgb & 255) / 255F * shade, 1)
                .uv(Float.intBitsToFloat(data[o + 4]), Float.intBitsToFloat(data[o + 5])).overlayCoords(OverlayTexture.NO_OVERLAY).uv2(light)
                .normal(turn, way.getStepX(), way.getStepY(), way.getStepZ()).endVertex();
        }
    }
}
