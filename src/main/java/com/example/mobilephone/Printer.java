package com.example.mobilephone;

import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.material.MapColor;
import net.minecraft.world.level.saveddata.maps.MapId;
import net.minecraft.world.level.saveddata.maps.MapItemSavedData;

/** Печатает картинку на карте: её можно повесить в рамке. */
final class Printer {
    static boolean has(ServerPlayer p) {
        return p.getInventory().contains(new ItemStack(MobilePhone.PRINTER.get()));
    }

    static void photo(ServerPlayer p, byte[] frame) {
        int[] rgb = new int[128 * 128];
        java.util.Arrays.fill(rgb, 0xFFFFFF);
        for (int y = 0; y < 96; y++)
            for (int x = 0; x < 128; x++) {
                int i = (y * 72 / 96 * 96 + x * 96 / 128) * 2;
                int c = ((frame[i] & 255) << 8) | (frame[i + 1] & 255);
                rgb[(y + 16) * 128 + x] = ((c >> 11) << 19) | (((c >> 5) & 63) << 10) | ((c & 31) << 3);
            }
        print(p, rgb, "", "Фото");
    }

    /** Декоративный код канала: камера читает ссылку из самой карты. */
    static void code(ServerPlayer p, String link, String title) {
        int[] rgb = new int[128 * 128];
        java.util.Random random = new java.util.Random(link.hashCode());
        java.util.Arrays.fill(rgb, 0xFFFFFF);
        for (int cy = 0; cy < 21; cy++)
            for (int cx = 0; cx < 21; cx++) {
                boolean corner = (cx < 7 || cx > 13) && cy < 7 || cx < 7 && cy > 13;
                int ring = Math.max(Math.abs(cx - (cx > 13 ? 17 : 3)), Math.abs(cy - (cy > 13 ? 17 : 3)));
                boolean dark = corner ? ring != 2 : random.nextBoolean();
                if (dark)
                    for (int y = 0; y < 5; y++)
                        for (int x = 0; x < 5; x++) rgb[(11 + cy * 5 + y) * 128 + 11 + cx * 5 + x] = 0x1565A0;
            }
        print(p, rgb, link, "Канал: " + title);
    }

    private static void print(ServerPlayer p, int[] rgb, String link, String name) {
        ServerLevel level = p.serverLevel();
        MapItemSavedData data = MapItemSavedData.createFresh(0, 0, (byte) 0, false, false, level.dimension()).locked();
        for (int i = 0; i < rgb.length; i++) data.setColor(i % 128, i / 128, nearest(rgb[i]));
        MapId id = level.getFreeMapId();
        level.setMapData(id, data);
        ItemStack stack = new ItemStack(Items.FILLED_MAP);
        stack.set(DataComponents.MAP_ID, id);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        if (!link.isEmpty()) {
            CompoundTag tag = new CompoundTag();
            tag.putString("tgLink", link);
            stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        }
        if (!p.getInventory().add(stack)) p.drop(stack, false);
    }

    private static byte nearest(int rgb) {
        int best = Integer.MAX_VALUE;
        byte result = 0;
        for (int id = 1; id < 62; id++)
            for (MapColor.Brightness level : MapColor.Brightness.values()) {
                int c = MapColor.byId(id).calculateRGBColor(level); // ABGR
                int r = (c & 255) - (rgb >> 16 & 255), g = (c >> 8 & 255) - (rgb >> 8 & 255),
                        b = (c >> 16 & 255) - (rgb & 255);
                int distance = r * r + g * g + b * b;
                if (distance < best) {
                    best = distance;
                    result = MapColor.byId(id).getPackedId(level);
                }
            }
        return result;
    }
}
