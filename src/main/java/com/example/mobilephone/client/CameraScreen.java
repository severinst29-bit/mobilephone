package com.example.mobilephone.client;

import net.minecraft.client.CameraType;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** Фронтальная камера = вид на себя, задняя = вид от первого лица. */
public class CameraScreen extends Screen {
    private CameraType before;
    private boolean hidGui, front = true, shoot;
    private long savedUntil;

    public CameraScreen() { super(Component.literal("Camera")); }

    @Override
    protected void init() {
        if (before == null) {
            before = minecraft.options.getCameraType();
            hidGui = minecraft.options.hideGui;
        }
        minecraft.options.hideGui = true;
        apply();
        int cx = width / 2, by = height - 28;
        addRenderableWidget(Button.builder(Component.literal("Перевернуть"), b -> { front = !front; apply(); })
                .bounds(cx - 130, by, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Снимок"), b -> shoot = true)
                .bounds(cx - 40, by, 80, 20).build());
        addRenderableWidget(Button.builder(Component.literal("Назад"), b -> minecraft.setScreen(new PhoneScreen()))
                .bounds(cx + 50, by, 80, 20).build());
    }

    private void apply() {
        minecraft.options.setCameraType(front ? CameraType.THIRD_PERSON_FRONT : CameraType.FIRST_PERSON);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        if (shoot) {
            // на экране пока только мир: кнопки не попадут на фото
            shoot = false;
            Screenshot.grab(minecraft.gameDirectory, minecraft.getMainRenderTarget(), message -> {});
            savedUntil = System.currentTimeMillis() + 2000;
        }
        g.drawCenteredString(font, front ? "Фронтальная камера" : "Задняя камера", width / 2, 8, 0xFFFFFFFF);
        if (System.currentTimeMillis() < savedUntil)
            g.drawCenteredString(font, "Фото сохранено в папку screenshots", width / 2, 22, 0xFF30C75E);
        for (var child : children())
            if (child instanceof Button button) button.render(g, mouseX, mouseY, pt);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        if (minecraft.player != null) minecraft.player.turn(dx * 4, dy * 4);
        return true;
    }

    @Override
    public void removed() {
        minecraft.options.setCameraType(before);
        minecraft.options.hideGui = hidGui;
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
