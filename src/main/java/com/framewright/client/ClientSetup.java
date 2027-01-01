package com.framewright.client;

import java.util.Map;

import com.framewright.Blocks;
import com.framewright.Framewright;
import com.framewright.Cover;
import com.framewright.CoverEntity;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.DyeColor;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.client.renderer.entity.NoopRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.client.event.ModelEvent;
import net.minecraftforge.client.event.RegisterColorHandlersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.registries.RegistryObject;

@Mod.EventBusSubscriber(modid = Framewright.ID, bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class ClientSetup {
    private ClientSetup() {
    }

    /** Wraps every model of this mod, so that its wooden frame can take the look of another block. */
    @SubscribeEvent
    public static void wrap(ModelEvent.ModifyBakingResult event) {
        CoverModel.forget();
        for (Map.Entry<ResourceLocation, BakedModel> entry : event.getModels().entrySet()) {
            if (entry.getKey() instanceof ModelResourceLocation id && id.getNamespace().equals(Framewright.ID) && entry.getValue() != null
                    && !(entry.getValue() instanceof CoverModel)) {
                boolean item = id.getVariant().equals("inventory");
                if (!item || Shapes3d.itemShape(id.getPath()) != null) {
                    entry.setValue(new CoverModel(entry.getValue(), item ? id.getPath() : null));
                }
            }
        }
    }

    @SubscribeEvent
    public static void screens(net.minecraftforge.fml.event.lifecycle.FMLClientSetupEvent event) {
        event.enqueueWork(() -> net.minecraft.client.gui.screens.MenuScreens.register(Framewright.BENCH_MENU.get(), BenchScreen::new));
    }

    /** The strong street lights say how much further they light, as their icons look the same. */
    @SubscribeEvent
    public static void marks(net.minecraftforge.client.event.RegisterItemDecorationsEvent event) {
        for (RegistryObject<Block> one : java.util.List.of(Framewright.BRIGHT_STREET_LIGHT, Framewright.BRIGHTEST_STREET_LIGHT)) {
            String text = "+" + ((com.framewright.Lights.Post) one.get()).further;
            event.register(one.get(), (g, font, stack, x, y) -> {
                g.pose().pushPose();
                g.pose().translate(0, 0, 200);
                g.drawString(font, text, x - 1, y - 1, 0xFFFFD83D, true);
                g.pose().popPose();
                return true;
            });
        }
    }

    @SubscribeEvent
    public static void renderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(Framewright.STORE_ENTITY.get(), ShelfRenderer::new);
        event.registerBlockEntityRenderer(Framewright.SIGN_ENTITY.get(), SignRenderer::new);
        event.registerBlockEntityRenderer(Framewright.CHAIN_ENTITY.get(), ChainRenderer::new);
        event.registerBlockEntityRenderer(Framewright.MOVING_ENTITY.get(), MoveRenderer::new);
        event.registerBlockEntityRenderer(Framewright.BELL_ENTITY.get(), MoveRenderer::new);
        event.registerEntityRenderer(Framewright.SEAT.get(), NoopRenderer::new);
    }

    @SubscribeEvent
    public static void colors(RegisterColorHandlersEvent.Block event) {
        event.register(ClientSetup::color, Framewright.ALL.values().stream().map(RegistryObject::get).toArray(Block[]::new));
    }

    /** Tint numbers are packed by {@link CoverModel}: the covering block's own number, plus whether dye applies. */
    private static int color(BlockState state, BlockAndTintGetter level, BlockPos pos, int tint) {
        CoverEntity entity = level == null || pos == null ? null : Cover.at(level, pos);
        if (entity == null) {
            return -1;
        }
        CoverEntity.Look look = entity.look();
        int rgb = 0xFFFFFF;
        if (tint < CoverModel.TINT) { // particles ask with plain numbers
            return look.cover() == null ? -1 : Minecraft.getInstance().getBlockColors().getColor(look.cover(), level, pos, tint);
        }
        int packed = tint - CoverModel.TINT;
        int source = packed & 7;
        int own = (packed >> 4) - 1;
        Direction side = source > 0 && source < CoverModel.INSERT ? Direction.values()[source - 1] : null;
        BlockState from = source == CoverModel.INSERT ? look.insert() : look.coverOn(side);
        if (own == CoverModel.BULB) {
            float[] by = DyeColor.byId(Math.max(0, look.dyeOn(null))).getTextureDiffuseColors();
            float most = Math.max(0.35F, Math.max(by[0], Math.max(by[1], by[2])));
            return multiply(rgb, new float[] {glow(by[0] / most), glow(by[1] / most), glow(by[2] / most)});
        }
        if (own == CoverModel.SEA) {
            return net.minecraft.client.renderer.BiomeColors.getAverageWaterColor(level, pos);
        }
        if (own == CoverModel.GRASS) {
            rgb = net.minecraft.client.renderer.BiomeColors.getAverageGrassColor(level, pos);
        } else if (own >= 0 && from != null) {
            rgb = Minecraft.getInstance().getBlockColors().getColor(from, level, pos, own) & 0xFFFFFF;
        }
        int dye = look.dyeOn(side);
        return (packed >> 3 & 1) == 1 && dye >= 0 ? multiply(rgb, DyeColor.byId(dye).getTextureDiffuseColors()) : rgb;
    }

    private static float glow(float part) {
        return 0.18F + 0.82F * part;
    }

    private static int multiply(int rgb, float[] by) {
        return (int) ((rgb >> 16 & 255) * by[0]) << 16 | (int) ((rgb >> 8 & 255) * by[1]) << 8 | (int) ((rgb & 255) * by[2]);
    }
}
