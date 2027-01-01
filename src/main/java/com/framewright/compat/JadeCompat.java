package com.framewright.compat;

import com.framewright.Framewright;
import com.framewright.Cover;
import com.framewright.CoverEntity;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import snownee.jade.api.BlockAccessor;
import snownee.jade.api.IBlockComponentProvider;
import snownee.jade.api.ITooltip;
import snownee.jade.api.IWailaClientRegistration;
import snownee.jade.api.IWailaPlugin;
import snownee.jade.api.WailaPlugin;
import snownee.jade.api.config.IPluginConfig;

/** Shows what a block is covered with in Jade's tooltip. */
@WailaPlugin
public class JadeCompat implements IWailaPlugin, IBlockComponentProvider {
    private static final ResourceLocation UID = new ResourceLocation(Framewright.ID, "cover");

    @Override
    public void registerClient(IWailaClientRegistration registration) {
        registration.registerBlockComponent(this, Block.class);
    }

    @Override
    public void appendTooltip(ITooltip tooltip, BlockAccessor accessor, IPluginConfig config) {
        if (accessor.getBlock() instanceof Cover.Coverable && accessor.getBlockEntity() instanceof CoverEntity entity) {
            if (entity.look().cover() != null) {
                tooltip.add(Component.translatable("message.framewright.covered", entity.look().cover().getBlock().getName()));
            }
            if (entity.look().insert() != null) {
                tooltip.add(entity.look().insert().getBlock().getName());
            }
        }
    }

    @Override
    public ResourceLocation getUid() {
        return UID;
    }
}
