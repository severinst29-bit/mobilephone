package com.example.mobilephone.client;

import com.example.mobilephone.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.FormattedCharSequence;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

public class TelegramScreen extends Screen {
    private static final int W = 180, H = 230, BLUE = 0xFF2AABEE, DARK = 0xFF17212B, ROW = 0xFF242F3D;
    static CompoundTag state = new CompoundTag();

    private record Hit(int x, int y, int w, int h, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();
    private final long opened = System.currentTimeMillis();
    private EditBox first, second;
    private boolean profile;
    private String view = "";
    private int x, y, mx, my, scroll;

    public TelegramScreen() {
        super(Component.literal("Telegram"));
        state = new CompoundTag();
    }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;
        first = box(first);
        second = box(second);
        if (state.isEmpty()) send("tg_sync", "", "");
    }

    private EditBox box(EditBox old) {
        EditBox box = new EditBox(font, x + 14, y, W - 28, 12, Component.empty());
        box.setMaxLength(120);
        box.setBordered(false);
        if (old != null) box.setValue(old.getValue());
        box.visible = false;
        return addWidget(box);
    }

    private static void send(String type, String a, String b) {
        Net.CHANNEL.send(new Net.Action(type, a, b), PacketDistributor.SERVER.noArg());
    }

    private void button(GuiGraphics g, int bx, int by, int w, int h, int color, String label, Runnable run) {
        g.fill(bx, by, bx + w, by + h, color);
        if (mx >= bx && mx < bx + w && my >= by && my < by + h) g.fill(bx, by, bx + w, by + h, 0x30FFFFFF);
        g.drawString(font, font.plainSubstrByWidth(label, w - 6), bx + 4, by + (h - 8) / 2, 0xFFFFFFFF, false);
        hits.add(new Hit(bx, by, w, h, run));
    }

    private void field(GuiGraphics g, EditBox box, int by, String hint, float pt) {
        box.setY(by + 3);
        box.visible = true;
        box.setHint(Component.literal(hint));
        g.fill(x + 8, by, x + W - 8, by + 15, 0xFF0E1621);
        box.render(g, mx, my, pt);
    }

    private void text(GuiGraphics g, String s, int by, int color) {
        g.drawString(font, font.plainSubstrByWidth(s, W - 16), x + 8, by, color, false);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        mx = mouseX;
        my = mouseY;
        hits.clear();
        Video.capture();
        first.visible = second.visible = false;
        String step = state.getString("step");
        String now = step + state.getString("open") + profile;
        if (!now.equals(view)) {
            view = now;
            first.setValue("");
            second.setValue("");
            setFocused(null);
            scroll = 0;
        }
        float t = Math.min(1F, (System.currentTimeMillis() - opened) / 200F);
        g.fill(0, 0, width, height, 0x80000000);
        g.pose().pushPose();
        g.pose().translate(0, (1 - t) * (height - y), 0);
        g.fill(x - 4, y - 4, x + W + 4, y + H + 4, 0xFF000000);
        g.fill(x, y, x + W, y + H, DARK);
        g.fill(x, y, x + W, y + 20, BLUE);
        text(g, "Telegram", y + 6, 0xFFFFFFFF);
        button(g, x + W - 20, y + 3, 16, 14, 0x40000000, "x", () -> minecraft.setScreen(new PhoneScreen()));

        switch (step) {
            case "number" -> {
                text(g, "Ваш номер телефона", y + 40, 0xFFFFFFFF);
                field(g, first, y + 56, "Только цифры", pt);
                button(g, x + 8, y + 80, W - 16, 18, BLUE, "Получить код", () -> send("tg_number", first.getValue(), ""));
            }
            case "code" -> {
                text(g, "Введите код из чата игры", y + 40, 0xFFFFFFFF);
                field(g, first, y + 56, "4 цифры", pt);
                button(g, x + 8, y + 80, W - 16, 18, BLUE, "Подтвердить", () -> send("tg_code", first.getValue(), ""));
                button(g, x + 8, y + 102, W - 16, 18, ROW, "Новый код (раз в минуту)",
                        () -> send("tg_number", state.getString("pendingNumber"), ""));
            }
            case "profile" -> {
                text(g, "Создайте профиль", y + 40, 0xFFFFFFFF);
                field(g, first, y + 56, "username (латиницей)", pt);
                field(g, second, y + 76, "Имя профиля", pt);
                button(g, x + 8, y + 100, W - 16, 18, BLUE, "Готово", () -> send("tg_profile", first.getValue(), second.getValue()));
            }
            case "main" -> {
                if (!state.getString("open").isEmpty()) chat(g, pt);
                else if (profile) profile(g, pt);
                else chats(g, pt);
            }
            default -> text(g, "Загрузка...", y + 40, 0xFFFFFFFF);
        }
        String note = state.getString("note");
        if (!note.isEmpty()) text(g, note, y + H - 11, 0xFFFFD166);
        g.pose().popPose();
    }

    private void chats(GuiGraphics g, float pt) {
        field(g, first, y + 24, "Поиск, @username, название", pt);
        button(g, x + 8, y + 42, 52, 15, ROW, "Написать", () -> send("tg_dm", first.getValue(), ""));
        button(g, x + 64, y + 42, 52, 15, ROW, "+Группа", () -> send("tg_new", "g", first.getValue()));
        button(g, x + 120, y + 42, 52, 15, ROW, "+Канал", () -> send("tg_new", "c", first.getValue()));
        ListTag all = state.getList("chats", Tag.TAG_COMPOUND);
        List<CompoundTag> shown = new ArrayList<>();
        String query = first.getValue().toLowerCase(Locale.ROOT);
        for (int i = 0; i < all.size(); i++)
            if (all.getCompound(i).getString("title").toLowerCase(Locale.ROOT).contains(query)) shown.add(all.getCompound(i));
        scroll = Math.min(scroll, Math.max(0, shown.size() - 7));
        for (int i = scroll, cy = y + 62; i < Math.min(shown.size(), scroll + 7); i++, cy += 19) {
            CompoundTag row = shown.get(i);
            String type = row.getString("type");
            String label = (type.equals("g") ? "[Группа] " : type.equals("c") ? "[Канал] " : "") + row.getString("title");
            button(g, x + 8, cy, W - 16, 17, ROW, label, () -> send("tg_open", row.getString("id"), ""));
        }
        button(g, x + 8, y + 198, W - 16, 17, ROW, "Мой профиль", () -> profile = true);
    }

    private void profile(GuiGraphics g, float pt) {
        text(g, state.getString("name"), y + 32, 0xFFFFFFFF);
        text(g, "@" + state.getString("user"), y + 46, BLUE);
        text(g, "Номер: " + state.getString("number"), y + 60, 0xFFAAB0C0);
        field(g, first, y + 80, "Новое имя", pt);
        button(g, x + 8, y + 100, W - 16, 17, BLUE, "Сохранить", () -> send("tg_name", first.getValue(), ""));
        button(g, x + 8, y + 122, W - 16, 17, ROW, "Назад", () -> profile = false);
    }

    private void chat(GuiGraphics g, float pt) {
        boolean group = !state.getString("type").equals("p");
        button(g, x + 4, y + 22, 18, 14, ROW, "<", () -> send("tg_open", "", ""));
        g.drawString(font, font.plainSubstrByWidth(state.getString("title"), W - 60), x + 28, y + 25, 0xFFFFFFFF, false);
        if (group) button(g, x + W - 24, y + 22, 20, 14, ROW, "...", () -> scroll = scroll < 0 ? 0 : -1);
        if (scroll < 0) {
            field(g, second, y + 50, "@username участника", pt);
            button(g, x + 8, y + 72, W - 16, 17, BLUE, "Добавить", () -> send("tg_add", second.getValue(), ""));
            button(g, x + 8, y + 94, W - 16, 17, 0xFFE5484D, "Покинуть", () -> send("tg_leave", "", ""));
            return;
        }
        ListTag messages = state.getList("messages", Tag.TAG_COMPOUND);
        List<FormattedCharSequence> lines = new ArrayList<>();
        List<String> media = new ArrayList<>();
        for (int i = 0; i < messages.size(); i++) {
            CompoundTag m = messages.getCompound(i);
            for (FormattedCharSequence line : font.split(Component.literal(m.getString("from") + ": " + m.getString("text")), W - 16)) {
                lines.add(line);
                media.add(m.getString("media"));
            }
        }
        int cy = y + 40;
        for (int i = Math.max(0, lines.size() - 13); i < lines.size(); i++, cy += 10) {
            String id = media.get(i);
            g.drawString(font, lines.get(i), x + 8, cy, id.isEmpty() ? 0xFFFFFFFF : BLUE, false);
            if (!id.isEmpty()) hits.add(new Hit(x + 8, cy, W - 16, 10, () -> send("tg_play", id, "")));
        }

        String recording = state.getString("recording");
        if (recording.equals("c")) {
            Video.start();
            text(g, "Идёт запись кружка (до 8 с)", y + 168, 0xFFE5484D);
        } else {
            Video.stop();
            if (recording.equals("v")) text(g, "Говорите... (до 30 с)", y + 168, 0xFFE5484D);
            else if (Video.remote() != null) circle(g, x + W / 2 - 48, y + 60);
        }
        if (!state.getBoolean("canWrite")) return;
        if (recording.isEmpty()) {
            button(g, x + 8, y + 179, 80, 15, ROW, "Голосовое", () -> send("tg_rec", "v", ""));
            button(g, x + 92, y + 179, 80, 15, ROW, "Кружок", () -> send("tg_rec", "c", ""));
        } else {
            button(g, x + 8, y + 179, 80, 15, BLUE, "Отправить", () -> send("tg_stop", "", ""));
            button(g, x + 92, y + 179, 80, 15, ROW, "Отмена", () -> send("tg_cancel", "", ""));
        }
        field(g, first, y + 198, "Сообщение, Enter", pt);
    }

    /** Квадратная середина кадра, углы закрашены, получается круг. */
    private void circle(GuiGraphics g, int cx, int cy) {
        g.blit(Video.remote(), cx, cy, 96, 96, 12, 0, 72, 72, Net.VIDEO_W, Net.VIDEO_H);
        for (int row = 0; row < 96; row++) {
            double d = row + 0.5 - 48;
            int cut = 48 - (int) Math.sqrt(48 * 48 - d * d);
            g.fill(cx, cy + row, cx + cut, cy + row + 1, DARK);
            g.fill(cx + 96 - cut, cy + row, cx + 96, cy + row + 1, DARK);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0)
            for (Hit h : List.copyOf(hits))
                if (mouseX >= h.x && mouseX < h.x + h.w && mouseY >= h.y && mouseY < h.y + h.h) {
                    h.run.run();
                    return true;
                }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        if (scroll >= 0) scroll = Math.max(0, scroll - (int) Math.signum(dy));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && getFocused() == first && !state.getString("open").isEmpty()) {
            send("tg_send", first.getValue(), "");
            first.setValue("");
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() { Video.stop(); Video.forget(); if (minecraft.getConnection() != null) send("tg_sync", "", ""); }

    @Override
    public boolean isPauseScreen() { return false; }
}
