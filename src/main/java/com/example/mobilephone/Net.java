package com.example.mobilephone;

import com.example.mobilephone.client.ClientPhone;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.event.network.CustomPayloadEvent;
import net.minecraftforge.network.ChannelBuilder;
import net.minecraftforge.network.NetworkDirection;
import net.minecraftforge.network.SimpleChannel;

public final class Net {
    public static final SimpleChannel CHANNEL = ChannelBuilder
            .named(ResourceLocation.fromNamespaceAndPath(MobilePhone.ID, "main"))
            .networkProtocolVersion(1).simpleChannel();

    public record Action(String type, String a, String b) {
        void encode(FriendlyByteBuf buf) { buf.writeUtf(type, 32); buf.writeUtf(a, 128); buf.writeUtf(b, 128); }
        static Action decode(FriendlyByteBuf buf) { return new Action(buf.readUtf(32), buf.readUtf(128), buf.readUtf(128)); }
        void handle(CustomPayloadEvent.Context ctx) {
            if (ctx.getSender() != null) Server.handle(ctx.getSender(), this);
            ctx.setPacketHandled(true);
        }
    }

    public record Sync(CompoundTag tag) {
        void encode(FriendlyByteBuf buf) { buf.writeNbt(tag); }
        static Sync decode(FriendlyByteBuf buf) { return new Sync(buf.readNbt()); }
        void handle(CustomPayloadEvent.Context ctx) {
            ClientPhone.receive(tag); // пакет приходит только на клиент
            ctx.setPacketHandled(true);
        }
    }

    public static final int VIDEO_W = 96, VIDEO_H = 72, FRAME = VIDEO_W * VIDEO_H * 2;

    public record VideoUp(byte[] data) {
        void encode(FriendlyByteBuf buf) { buf.writeByteArray(data); }
        static VideoUp decode(FriendlyByteBuf buf) { return new VideoUp(buf.readByteArray(FRAME)); }
        void handle(CustomPayloadEvent.Context ctx) {
            if (ctx.getSender() != null) Server.video(ctx.getSender(), data);
            ctx.setPacketHandled(true);
        }
    }

    public record VideoDown(byte[] data) {
        void encode(FriendlyByteBuf buf) { buf.writeByteArray(data); }
        static VideoDown decode(FriendlyByteBuf buf) { return new VideoDown(buf.readByteArray(FRAME)); }
        void handle(CustomPayloadEvent.Context ctx) {
            ClientPhone.video(data);
            ctx.setPacketHandled(true);
        }
    }

    public static void register() {
        CHANNEL.messageBuilder(VideoUp.class, 2, NetworkDirection.PLAY_TO_SERVER)
                .encoder(VideoUp::encode).decoder(VideoUp::decode).consumerMainThread(VideoUp::handle).add();
        CHANNEL.messageBuilder(VideoDown.class, 3, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(VideoDown::encode).decoder(VideoDown::decode).consumerMainThread(VideoDown::handle).add();
        CHANNEL.messageBuilder(Action.class, 0, NetworkDirection.PLAY_TO_SERVER)
                .encoder(Action::encode).decoder(Action::decode).consumerMainThread(Action::handle).add();
        CHANNEL.messageBuilder(Sync.class, 1, NetworkDirection.PLAY_TO_CLIENT)
                .encoder(Sync::encode).decoder(Sync::decode).consumerMainThread(Sync::handle).add();
    }
}
