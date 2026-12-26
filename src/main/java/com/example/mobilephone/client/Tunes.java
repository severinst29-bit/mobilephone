package com.example.mobilephone.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.sounds.SoundEvents;

/** Мелодии из нот нотного блока (0..24, -1 = пауза). */
final class Tunes {
    static final String[] RINGS = {"Классика", "Вальс", "Аркада", "Моя мелодия"};
    private static final int[][] PRESETS = {
            {18, 22, 25 - 1, 22, 18, 22, 24, -1},
            {6, 13, 13, 11, 18, 18, 15, 22, 22, -1},
            {6, 10, 13, 18, 13, 18, 22, 18, -1}};
    private static final int[][] NOTES = {{18, 24}, {13, -1, 13}, {24, 20, 17}};
    private static int[] playing;
    static int instrument;
    private static int pos, ticks;

    static int[] parse(String text) {
        if (text.isEmpty()) return new int[0];
        String[] parts = text.split(",");
        int[] notes = new int[parts.length];
        for (int i = 0; i < parts.length; i++) notes[i] = Math.min(24, Integer.parseInt(parts[i]));
        return notes;
    }

    static void play(int[] notes) { playing = notes; pos = 0; ticks = 0; }
    static void stop() { playing = null; }
    static boolean idle() { return playing == null; }

    static void ring(int index, String custom) {
        int[] own = parse(custom);
        play(index == 3 && own.length > 0 ? own : PRESETS[index == 3 ? 0 : index]);
    }

    static void notification(int index) { play(NOTES[index]); }

    static void note(int n) {
        var sound = switch (instrument) {
            case 1 -> SoundEvents.NOTE_BLOCK_BASS.value();
            case 2 -> SoundEvents.NOTE_BLOCK_FLUTE.value();
            case 3 -> SoundEvents.NOTE_BLOCK_BELL.value();
            default -> SoundEvents.NOTE_BLOCK_HARP.value();
        };
        Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(
                sound, (float) Math.pow(2, (n - 12) / 12.0)));
    }

    static void tick() {
        if (playing == null || ticks++ % 4 != 0) return;
        if (pos >= playing.length) { playing = null; return; }
        int n = playing[pos++];
        if (n >= 0) note(n);
    }
}
