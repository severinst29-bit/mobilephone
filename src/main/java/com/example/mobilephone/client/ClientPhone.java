package com.example.mobilephone.client;

import com.example.mobilephone.MobilePhone;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;

@Mod.EventBusSubscriber(modid = MobilePhone.ID, value = Dist.CLIENT)
public final class ClientPhone {
    static CompoundTag state = new CompoundTag();
    static String toast = "";
    static long toastUntil;
    private static boolean ringingNow;

    public static void video(byte[] data) { Video.receive(data); }

    public static void receive(CompoundTag tag) {
        Minecraft mc = Minecraft.getInstance();
        if (tag.contains("tt")) {
            if (mc.screen instanceof TikTokScreen screen) screen.update(tag.getCompound("tt"));
            return;
        }
        if (tag.contains("tg")) {
            if (!tag.getCompound("tg").getString("open").equals(TelegramScreen.state.getString("open"))) Video.forget();
            TelegramScreen.state = tag.getCompound("tg");
            String alert = TelegramScreen.state.getString("alert");
            if (!alert.isEmpty() && mc.player != null && !state.getBoolean("quiet")) {
                mc.player.displayClientMessage(Component.literal("[Telegram] " + alert), true);
                if (!state.getBoolean("mute")) Tunes.notification(state.getInt("note"));
            }
            return;
        }
        String before = state.getCompound("call").getString("state");
        state = tag;
        if (!tag.getCompound("call").getString("state").equals("active")) {
            Video.stop();
            Video.forget();
        }
        String now = tag.getCompound("call").getString("state");
        String text = tag.getString("toast");
        if (!text.isEmpty()) {
            toast = text;
            toastUntil = System.currentTimeMillis() + 3000;
            if (!(mc.screen instanceof PhoneScreen) && mc.player != null && !tag.getBoolean("quiet"))
                mc.player.displayClientMessage(Component.literal("📱 " + text), true);
        }
        if (tag.getBoolean("beep") && !now.equals("in") && !tag.getBoolean("quiet") && !tag.getBoolean("mute"))
            Tunes.notification(tag.getInt("note"));
        boolean ringing = now.equals("in") && !before.equals("in");
        if (tag.getBoolean("open") || (ringing && (mc.screen == null || mc.screen instanceof CameraScreen) && !tag.getBoolean("quiet")))
            mc.setScreen(new PhoneScreen());
    }

    @SubscribeEvent
    public static void tick(TickEvent.ClientTickEvent.Post e) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) { state = new CompoundTag(); Tunes.stop(); return; }
        boolean ring = !state.getBoolean("mute") && state.getCompound("call").getString("state").equals("in");
        if (ring && (!ringingNow || Tunes.idle())) Tunes.ring(state.getInt("ring"), state.getString("melody"));
        if (!ring && ringingNow) Tunes.stop();
        ringingNow = ring;
        Tunes.tick();
    }
}
