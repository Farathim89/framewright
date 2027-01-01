package com.framewright;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.NetworkEvent;
import net.minecraftforge.network.NetworkRegistry;
import net.minecraftforge.network.simple.SimpleChannel;

/** The one thing a player sends: what they wrote on a sign. */
public final class Net {
    private static final String VERSION = "1";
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

    static void register() {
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

    public static void send(Written message) {
        CHANNEL.sendToServer(message);
    }
}
