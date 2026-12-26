package com.example.mobilephone;

import java.util.UUID;

/** Мост к Simple Voice Chat: без него мод работает, просто без голоса. */
public interface Voice {
    Voice[] HOOK = new Voice[1];
    boolean join(UUID a, UUID b);
    void leave(UUID a, UUID b);
    void play(net.minecraft.server.level.ServerPlayer player, java.util.List<byte[]> opus);
}
