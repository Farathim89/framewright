package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.block.SoundType;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** What a player sends: what they wrote on a sign, and the picture they chose for a flag. */
public final class Net {
    private static final String VERSION = "2";
    private static final SimpleChannel CHANNEL = NetworkRegistry.newSimpleChannel(new ResourceLocation(Framewright.ID, "main"), () -> VERSION, VERSION::equals, VERSION::equals);

    private Net() {
    }

    public record Written(BlockPos pos, boolean back, List<String> lines, int ink) {
        void encode(FriendlyByteBuf out) {
            out.writeBlockPos(pos);
            out.writeBoolean(back);
            out.writeByte(ink);
            for (int i = 0; i < SignEntity.LINES; i++) {
                out.writeUtf(lines.get(i), SignEntity.LONGEST);
            }
        }

        static Written decode(FriendlyByteBuf in) {
            BlockPos pos = in.readBlockPos();
            boolean back = in.readBoolean();
            int ink = in.readByte() & 15;
            List<String> lines = new ArrayList<>();
            for (int i = 0; i < SignEntity.LINES; i++) {
                lines.add(in.readUtf(SignEntity.LONGEST));
            }
            return new Written(pos, back, lines, ink);
        }
    }

    public record Painted(BlockPos pos, int picture, int ink) {
        void encode(FriendlyByteBuf out) {
            out.writeBlockPos(pos);
            out.writeByte(picture);
            out.writeByte(ink);
        }

        static Painted decode(FriendlyByteBuf in) {
            return new Painted(in.readBlockPos(), in.readByte(), in.readByte() & 15);
        }

        /** Only with the chisel in hand, and near enough. */
        public void paint(ServerPlayer player) {
            if (!player.level().isLoaded(pos) || !player.mayBuild() || !player.level().mayInteract(player, pos) || picture < 0 || picture > Flags.Pictured.PICTURES.size()
                    || player.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5) > 100) {
                return;
            }
            InteractionHand hand = player.getMainHandItem().is(Framewright.CHISEL.get()) ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            CoverEntity entity = Cover.at(player.level(), pos);
            if (entity == null || !(entity.getBlockState().getBlock() instanceof Flags.Pictured) || !player.getItemInHand(hand).is(Framewright.CHISEL.get())
                    || entity.look().picture() == picture && entity.look().ink() == ink) {
                return;
            }
            entity.setPicture(picture, ink);
            Cover.wear(player.getItemInHand(hand), player, hand);
            Cover.sound(player.level(), pos, SoundType.WOOL);
        }
    }

    static void register() {
        CHANNEL.registerMessage(1, Painted.class, Painted::encode, Painted::decode, (message, context) -> {
            NetworkEvent.Context from = context.get();
            from.enqueueWork(() -> {
                if (from.getSender() != null) {
                    message.paint(from.getSender());
                }
            });
            from.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
        CHANNEL.registerMessage(0, Written.class, Written::encode, Written::decode, (message, context) -> {
            NetworkEvent.Context from = context.get();
            from.enqueueWork(() -> {
                ServerPlayer player = from.getSender();
                if (player != null && player.level().isLoaded(message.pos) && player.level().getBlockEntity(message.pos) instanceof SignEntity sign) {
                    sign.write(player, message.back, message.lines, message.ink);
                }
            });
            from.setPacketHandled(true);
        }, Optional.of(NetworkDirection.PLAY_TO_SERVER));
    }

    public static void send(Painted message) {
        CHANNEL.sendToServer(message);
    }

    public static void send(Written message) {
        CHANNEL.sendToServer(message);
    }
}
