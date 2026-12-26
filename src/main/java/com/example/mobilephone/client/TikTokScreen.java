package com.example.mobilephone.client;

import com.example.mobilephone.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.network.PacketDistributor;

public class TikTokScreen extends Screen {
    private CompoundTag state = new CompoundTag();
    private EditBox input;
    private long recordStart;

    public TikTokScreen() { super(Component.literal("TikTok")); }

    private static void send(String type, String a) {
        Net.CHANNEL.send(new Net.Action(type, a, ""), PacketDistributor.SERVER.noArg());
    }

    void update(CompoundTag next) {
        if (!next.getString("id").equals(state.getString("id"))) Video.forget();
        Video.hold = true;
        if (next.getBoolean("recording") && !state.getBoolean("recording")) recordStart = System.currentTimeMillis();
        state = next;
        if (state.getBoolean("recording")) Video.start();
        else Video.stop();
        rebuildWidgets();
    }

    private void add(String label, int x, int y, int w, Runnable run) {
        addRenderableWidget(Button.builder(Component.literal(label), b -> run.run()).bounds(x, y, w, 20).build());
    }

    @Override
    protected void init() {
        int x = width / 2 - 100, y = height / 2 - 112;
        String old = input == null ? "" : input.getValue();
        boolean account = !state.getString("name").isEmpty();
        input = new EditBox(font, x, y + 152, 136, 20, Component.empty());
        input.setMaxLength(30);
        input.setValue(old);
        if (state.isEmpty()) {
            send("tt_sync", "");
        } else if (state.getBoolean("recording")) {
            add("Сменить камеру", x, y + 176, 98, () -> { Video.flip(); });
            add("Стоп", x + 102, y + 176, 98, () -> send("tt_stop", ""));
        } else if (state.getBoolean("draft")) {
            addRenderableWidget(input);
            input.setHint(Component.literal("Название"));
            add("Выложить", x + 140, y + 152, 60, () -> send("tt_publish", input.getValue()));
            add("Удалить", x + 50, y + 176, 100, () -> send("tt_cancel", ""));
        } else {
            String id = state.getString("id");
            if (!account) {
                addRenderableWidget(input);
                input.setHint(Component.literal("Имя аккаунта"));
                add("Создать", x + 140, y + 152, 60, () -> send("tt_register", input.getValue()));
            } else if (!id.isEmpty()) {
                add(state.getBoolean("liked") ? "Убрать лайк" : "Лайк", x, y + 152, 98, () -> send("tt_like", id));
                add(state.getBoolean("subscribed") ? "Отписаться" : "Подписаться", x + 102, y + 152, 98, () -> send("tt_sub", id));
            }
            add("< Назад", x, y + 176, 64, () -> send("tt_move", "-1"));
            add("Снять", x + 68, y + 176, 64, () -> send("tt_rec", ""));
            add("Дальше >", x + 136, y + 176, 64, () -> send("tt_move", "1"));
            add("Лента", x, y + 200, 49, () -> send("tt_mode", "feed"));
            add("Подписки", x + 51, y + 200, 52, () -> send("tt_mode", "subs"));
            add("Лайки", x + 105, y + 200, 46, () -> send("tt_mode", "liked"));
            add("Выход", x + 153, y + 200, 47, () -> minecraft.setScreen(new PhoneScreen()));
        }
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        Video.capture(); // до отрисовки, в кадре только мир
        int cx = width / 2, y = height / 2 - 112;
        g.fill(cx - 106, y - 4, cx + 106, y + 224, 0xF0000000);
        boolean recording = state.getBoolean("recording");
        ResourceLocation picture = recording ? Video.preview() : Video.remote();
        if (picture != null)
            g.blit(picture, cx - 80, y + 14, 160, 120, 0, 0, Net.VIDEO_W, Net.VIDEO_H, Net.VIDEO_W, Net.VIDEO_H);
        g.drawCenteredString(font, "TikTok", cx, y + 2, 0xFFFF3B6B);
        if (recording) {
            long seconds = (System.currentTimeMillis() - recordStart) / 1000;
            g.drawCenteredString(font, "Запись " + Math.min(seconds, 30) + " / 30 с", cx, y + 140, 0xFFFF5555);
            if (seconds >= 31) {
                recordStart = System.currentTimeMillis();
                send("tt_stop", "");
            }
        } else if (!state.getString("id").isEmpty() && !state.getBoolean("draft")) {
            g.drawCenteredString(font, "@" + state.getString("author") + "  " + state.getString("title"), cx, y + 137, 0xFFFFFFFF);
            g.drawCenteredString(font, "Лайков: " + state.getInt("likes"), cx, y + 147, 0xFFAAAAAA);
        } else if (!state.getBoolean("draft")) {
            g.drawCenteredString(font, "Видео пока нет", cx, y + 70, 0xFFAAAAAA);
        }
        g.drawCenteredString(font, state.getString("note"), cx, y + 226, 0xFFFFD166);
        for (var child : children())
            if (child instanceof Button button) button.render(g, mouseX, mouseY, pt);
            else if (child instanceof EditBox box) box.render(g, mouseX, mouseY, pt);
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (state.getBoolean("recording") && minecraft.player != null) {
            minecraft.player.turn(dx * 4, dy * 4);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    @Override
    public void removed() {
        Video.stop();
        Video.forget();
        if (minecraft.getConnection() != null) send("tt_close", "");
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
