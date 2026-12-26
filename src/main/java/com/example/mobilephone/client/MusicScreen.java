package com.example.mobilephone.client;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import javax.sound.sampled.*;
import java.io.*;
import java.util.*;

/** Студия: пианино, запись голоса и свои .wav из папки phone_music. */
public class MusicScreen extends Screen {
    private static final AudioFormat FORMAT = new AudioFormat(44100F, 16, 1, true, false);
    private static final String[] INSTRUMENTS = {"Арфа", "Бас", "Флейта", "Колокольчик"};
    private static final List<Integer> notes = new ArrayList<>();
    private volatile boolean recording;
    private volatile String status = "";
    private Clip clip;
    private int track;

    public MusicScreen() { super(Component.literal("Music")); }

    private File folder() {
        File dir = new File(Minecraft.getInstance().gameDirectory, "phone_music");
        dir.mkdirs();
        return dir;
    }

    private File[] tracks() {
        File[] files = folder().listFiles((d, name) -> name.toLowerCase(Locale.ROOT).endsWith(".wav"));
        if (files == null) return new File[0];
        Arrays.sort(files);
        return files;
    }

    private void add(String label, int x, int y, int w, Runnable run) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> run.run()).bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        int x = width / 2 - 140, y = height / 2 - 90;
        String[] names = {"До", "Ре", "Ми", "Фа", "Соль", "Ля", "Си", "До2"};
        int[] pitches = {6, 8, 10, 11, 13, 15, 17, 18};
        for (int i = 0; i < 8; i++) {
            int n = pitches[i];
            add(names[i], x + i * 35, y + 20, 34, () -> {
                Tunes.note(n);
                if (notes.size() < 128) notes.add(n);
            });
        }
        add("Инструмент: " + INSTRUMENTS[Tunes.instrument], x, y + 44, 138, () -> {
            Tunes.instrument = (Tunes.instrument + 1) % 4;
            rebuildWidgets();
        });
        add("Пауза", x + 142, y + 44, 68, () -> { if (notes.size() < 128) notes.add(-1); });
        add("Стереть", x + 214, y + 44, 66, () -> { if (!notes.isEmpty()) notes.remove(notes.size() - 1); });
        add(recording ? "Стоп записи" : "Записать голос", x, y + 72, 138, () -> {
            if (recording) recording = false;
            else record();
            rebuildWidgets();
        });
        File[] files = tracks();
        track = files.length == 0 ? 0 : track % files.length;
        add(files.length == 0 ? "Нет файлов .wav" : files[track].getName(), x + 142, y + 72, 138, () -> {
            track++;
            rebuildWidgets();
        });
        add("Мелодия", x, y + 100, 68, this::melody);
        add("Файл", x + 72, y + 100, 66, this::playFile);
        add("Всё вместе", x + 142, y + 100, 68, () -> { melody(); playFile(); });
        add("Стоп", x + 214, y + 100, 66, this::silence);
        add("Назад", x + 70, y + 128, 140, () -> minecraft.setScreen(new PhoneScreen()));
    }

    private void melody() { Tunes.play(notes.stream().mapToInt(Integer::intValue).toArray()); }

    private void playFile() {
        stopClip();
        File[] files = tracks();
        if (files.length == 0) { status = "Положите .wav в .minecraft/phone_music"; return; }
        try (AudioInputStream in = AudioSystem.getAudioInputStream(files[track % files.length])) {
            clip = AudioSystem.getClip();
            clip.open(in);
            clip.start();
        } catch (Exception e) {
            status = "Не удалось открыть файл";
        }
    }

    private void record() {
        recording = true;
        status = "Идёт запись (до 60 с)";
        File file = new File(folder(), "voice_" + System.currentTimeMillis() + ".wav");
        Thread thread = new Thread(() -> {
            try (TargetDataLine line = AudioSystem.getTargetDataLine(FORMAT)) {
                line.open(FORMAT);
                line.start();
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[4410];
                while (recording && out.size() < 44100 * 2 * 60)
                    out.write(buffer, 0, line.read(buffer, 0, buffer.length));
                byte[] pcm = out.toByteArray();
                AudioSystem.write(new AudioInputStream(new ByteArrayInputStream(pcm), FORMAT, pcm.length / 2),
                        AudioFileFormat.Type.WAVE, file);
                status = "Сохранено: " + file.getName();
            } catch (Exception e) {
                status = "Микрофон не найден или занят";
            }
            recording = false;
            Minecraft.getInstance().execute(() -> {
                if (Minecraft.getInstance().screen == this) rebuildWidgets();
            });
        }, "phone-recorder");
        thread.setDaemon(true);
        thread.start();
    }

    private void stopClip() {
        if (clip != null) clip.close();
        clip = null;
    }

    private void silence() {
        stopClip();
        Tunes.stop();
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        super.render(g, mouseX, mouseY, pt);
        int y = height / 2 - 90;
        g.drawCenteredString(font, "Музыка: нот " + notes.size() + "/128", width / 2, y + 6, 0xFFFFFFFF);
        g.drawCenteredString(font, status, width / 2, y + 156, 0xFFFFD166);
    }

    @Override
    public void removed() {
        recording = false;
        silence();
        Tunes.instrument = 0;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
