package com.example.mobilephone;

import de.maxhenkel.voicechat.api.*;
import de.maxhenkel.voicechat.api.events.EventRegistration;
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
    public void leave(UUID a, UUID b) {
        for (UUID id : new UUID[]{a, b}) {
            VoicechatConnection connection = api.getConnectionOf(id);
            if (connection != null) connection.setGroup(null);
        }
    }
}
