package com.example.mobilephone;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.audiochannel.StaticAudioChannel;
import de.maxhenkel.voicechat.api.events.EventRegistration;
import de.maxhenkel.voicechat.api.events.MicrophonePacketEvent;
import de.maxhenkel.voicechat.api.opus.OpusDecoder;
import de.maxhenkel.voicechat.api.events.VoicechatServerStartedEvent;
import java.util.UUID;

/** Этот класс загружает только сам Simple Voice Chat. */
@ForgeVoicechatPlugin
public class VoicePlugin implements VoicechatPlugin, Voice {
    private VoicechatServerApi api;

    @Override
    public String getPluginId() { return MobilePhone.ID; }

    @Override
    public void registerEvents(EventRegistration registration) {
        registration.registerEvent(VoicechatServerStartedEvent.class, e -> {
            api = e.getVoicechat();
            Voice.HOOK[0] = this;
        });
        registration.registerEvent(MicrophonePacketEvent.class, e -> {
            VoicechatConnection sender = e.getSenderConnection();
            // во время записи голос не слышен окружающим
            if (sender != null && Telegram.mic(sender.getPlayer().getUuid(), e.getPacket().getOpusEncodedData()))
                e.cancel();
        });
    }

    @Override
    public boolean join(UUID a, UUID b) {
        VoicechatConnection first = api.getConnectionOf(a), second = api.getConnectionOf(b);
        if (first == null || second == null) return false;
        Group group = api.groupBuilder()
                .setName("Phone call")
                .setPassword(UUID.randomUUID().toString())
                .setPersistent(false)
                .setType(Group.Type.ISOLATED)
                .build();
        first.setGroup(group);
        second.setGroup(group);
        return true;
    }

    @Override
    public void play(net.minecraft.server.level.ServerPlayer player, java.util.List<byte[]> opus) {
        VoicechatConnection connection = api.getConnectionOf(player.getUUID());
        if (connection == null || opus.isEmpty()) return;
        OpusDecoder decoder = api.createDecoder();
        java.util.List<short[]> parts = new java.util.ArrayList<>();
        int size = 0;
        for (byte[] frame : opus) {
            if (frame.length == 0) continue;
            short[] pcm = decoder.decode(frame);
            parts.add(pcm);
            size += pcm.length;
        }
        decoder.close();
        short[] all = new short[size];
        int at = 0;
        for (short[] part : parts) {
            System.arraycopy(part, 0, all, at, part.length);
            at += part.length;
        }
        StaticAudioChannel channel = api.createStaticAudioChannel(
                UUID.randomUUID(), api.fromServerLevel(player.serverLevel()), connection);
        if (channel != null) api.createAudioPlayer(channel, api.createEncoder(), all).startPlaying();
    }

    @Override
    public void leave(UUID a, UUID b) {
        for (UUID id : new UUID[]{a, b}) {
            VoicechatConnection connection = api.getConnectionOf(id);
            if (connection != null) connection.setGroup(null);
        }
    }
}
