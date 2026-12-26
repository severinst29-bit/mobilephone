package com.example.mobilephone.client;

import com.example.mobilephone.Net;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.PacketDistributor;

/** Видеозвонок: уменьшенный кадр своего вида уходит собеседнику. */
final class Video {
    static boolean on, front = true, hold;
    private static CameraType before;
    private static boolean hidGui;
    private static long sent, received;
    private static final DynamicTexture[] textures = new DynamicTexture[2]; // 0 собеседник, 1 своя
    private static final ResourceLocation[] locations = new ResourceLocation[2];
    private static long captured;

    static void start() {
        Minecraft mc = Minecraft.getInstance();
        if (on) return;
        before = mc.options.getCameraType();
        hidGui = mc.options.hideGui;
        on = true;
        front = true;
        sent = System.currentTimeMillis() + 300;
        mc.options.hideGui = true;
        apply();
    }

    static void stop() {
        if (!on) return;
        Minecraft mc = Minecraft.getInstance();
        on = false;
        mc.options.setCameraType(before);
        mc.options.hideGui = hidGui;
    }

    static void flip() { front = !front; apply(); }

    private static void apply() {
        Minecraft.getInstance().options.setCameraType(front ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
    }

    /** Вызывать до отрисовки телефона, тогда в кадре только мир. */
    static void capture() {
        long now = System.currentTimeMillis();
        if (!on || now - sent < 200) return;
        sent = now;
        byte[] data;
        try (NativeImage full = Screenshot.takeScreenshot(Minecraft.getInstance().getMainRenderTarget())) {
            data = encode(full);
        }
        load(1, data);
        captured = now;
        Net.CHANNEL.send(new Net.VideoUp(data), PacketDistributor.SERVER.noArg());
    }

    /** Последний снимок из папки screenshots, или null. */
    static byte[] lastPhoto() {
        java.io.File[] files = new java.io.File(Minecraft.getInstance().gameDirectory, "screenshots")
                .listFiles((dir, name) -> name.endsWith(".png"));
        if (files == null || files.length == 0) return null;
        java.io.File newest = java.util.Arrays.stream(files)
                .max(java.util.Comparator.comparingLong(java.io.File::lastModified)).get();
        try (java.io.InputStream in = new java.io.FileInputStream(newest); NativeImage image = NativeImage.read(in)) {
            return encode(image);
        } catch (java.io.IOException e) {
            return null;
        }
    }

    private static byte[] encode(NativeImage full) {
        byte[] data = new byte[Net.FRAME];
            int h = Math.min(full.getHeight(), full.getWidth() * 3 / 4), w = h * 4 / 3;
            int left = (full.getWidth() - w) / 2, top = (full.getHeight() - h) / 2, i = 0;
            for (int y = 0; y < Net.VIDEO_H; y++)
                for (int x = 0; x < Net.VIDEO_W; x++) {
                    int p = full.getPixelRGBA(left + x * w / Net.VIDEO_W, top + y * h / Net.VIDEO_H);
                    int c = ((p & 0xF8) << 8) | ((p >> 5) & 0x07E0) | ((p >> 19) & 0x1F);
                    data[i++] = (byte) (c >> 8);
                    data[i++] = (byte) c;
                }
        return data;
    }

    static void receive(byte[] data) {
        if (data.length != Net.FRAME) return;
        load(0, data);
        received = System.currentTimeMillis();
    }

    private static void load(int slot, byte[] data) {
        if (textures[slot] == null) {
            textures[slot] = new DynamicTexture(Net.VIDEO_W, Net.VIDEO_H, false);
            locations[slot] = Minecraft.getInstance().getTextureManager()
                    .register("mobilephone_video" + slot, textures[slot]);
        }
        NativeImage image = textures[slot].getPixels();
        if (image == null) return;
        for (int y = 0, i = 0; y < Net.VIDEO_H; y++)
            for (int x = 0; x < Net.VIDEO_W; x++, i += 2) {
                int c = ((data[i] & 255) << 8) | (data[i + 1] & 255);
                int r = (c >> 11) << 3, g = ((c >> 5) & 63) << 2, b = (c & 31) << 3;
                image.setPixelRGBA(x, y, 0xFF000000 | (b << 16) | (g << 8) | r);
            }
        textures[slot].upload();
    }

    /** Кадр собеседника или null, если его камера выключена. */
    static ResourceLocation remote() {
        return received > 0 && (hold || System.currentTimeMillis() - received < 1500) ? locations[0] : null;
    }

    static ResourceLocation preview() {
        return on && System.currentTimeMillis() - captured < 1500 ? locations[1] : null;
    }

    static void forget() { received = 0; hold = false; }
}
