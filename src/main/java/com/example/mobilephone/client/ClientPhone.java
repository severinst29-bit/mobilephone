package com.example.mobilephone.client;

import com.example.mobilephone.MobilePhone;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MobilePhone.ID, value = Dist.CLIENT)
public final class ClientPhone {
    static CompoundTag state = new CompoundTag();
    static String toast = "";
    static long toastUntil;
    private static int ticks;

    public static void receive(CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        String before = state.getCompound("call").getString("state");
        state = tag;
        String now = tag.getCompound("call").getString("state");
        String text = tag.getString("toast");
        if (!text.isEmpty()) {
            toast = text;
            toastUntil = System.currentTimeMillis() + 3000;
            if (!(mc.screen instanceof PhoneScreen) && mc.player != null && !tag.getBoolean("quiet"))
                mc.player.displayClientMessage(Component.literal("📱 " + text), true);
        }
        boolean ringing = now.equals("in") && !before.equals("in");
        if (tag.getBoolean("open") || (ringing && mc.screen == null && !tag.getBoolean("quiet")))
            mc.setScreen(new PhoneScreen());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { state = new CompoundTag(); return; }
        if (++ticks % 20 == 0 && !state.getBoolean("mute")
                && state.getCompound("call").getString("state").equals("in"))
            mc.getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.NOTE_BLOCK_CHIME, 1.2F));
    }
}
