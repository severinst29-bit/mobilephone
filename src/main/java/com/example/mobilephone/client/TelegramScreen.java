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
import java.text.SimpleDateFormat;
import java.util.*;

public class TelegramScreen extends Screen {
    private static final int W = 180, H = 230, BLUE = 0xFF2AABEE, DARK = 0xFF17212B, ROW = 0xFF242F3D;
    static CompoundTag state = new CompoundTag();

    private record Hit(int x, int y, int w, int h, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();
    private final long opened = System.currentTimeMillis();
    private EditBox first, second;
    private boolean profile, menu, pollPage;
    private final EditBox[] poll = new EditBox[6];
    private String lastRecording = "", playing = "";
    private long recordStart, playStart;
    private String selected = "", selectedText = "", editing = "", viewing = "";
    private boolean selectedMine;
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
        for (int i = 0; i < 6; i++) {
            poll[i] = box(poll[i]);
            poll[i].setMaxLength(i == 0 ? 60 : 22);
        }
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
        for (EditBox box : poll) box.visible = false;
        String step = state.getString("step");
        if (!view.startsWith(step + state.getString("open") + "|")) menu = pollPage = false;
        String now = step + state.getString("open") + "|" + profile + menu + pollPage;
        if (!now.equals(view)) {
            view = now;
            first.setValue("");
            second.setValue("");
            setFocused(null);
            scroll = 0;
            selected = editing = viewing = "";
            for (EditBox box : poll) box.setValue("");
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
        button(g, x + 8, y + 42, 52, 15, ROW, "Написать", () -> send(first.getValue().startsWith("tg/") ? "tg_join" : "tg_dm", first.getValue(), ""));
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
        button(g, x + 8, y + 122, W - 16, 17, ROW, "Скопировать @username",
                () -> minecraft.keyboardHandler.setClipboard("@" + state.getString("user")));
        button(g, x + 8, y + 144, W - 16, 17, ROW, "Назад", () -> profile = false);
    }

    private record Row(FormattedCharSequence text, int color, Runnable click) {}

    private static String clock(long seconds) {
        return String.format("%d:%02d", seconds / 60, seconds % 60);
    }

    private void add(List<Row> rows, String s, int color, Runnable click) {
        for (FormattedCharSequence line : font.split(Component.literal(s), W - 16))
            rows.add(new Row(line, color, click));
    }

    private void chat(GuiGraphics g, float pt) {
        boolean group = !state.getString("type").equals("p");
        boolean canWrite = state.getBoolean("canWrite");
        String recording = state.getString("recording");
        if (!recording.equals(lastRecording)) {
            lastRecording = recording;
            recordStart = System.currentTimeMillis();
        }
        button(g, x + 4, y + 22, 18, 14, ROW, "<", () -> send("tg_open", "", ""));
        g.drawString(font, font.plainSubstrByWidth(state.getString("title"), W - 110), x + 28, y + 25, 0xFFFFFFFF, false);
        if (group && canWrite && recording.isEmpty())
            button(g, x + W - 70, y + 22, 42, 14, ROW, "Опрос", () -> { pollPage = !pollPage; menu = false; });
        if (group) button(g, x + W - 24, y + 22, 20, 14, ROW, "...", () -> { menu = !menu; pollPage = false; });
        if (menu) {
            field(g, second, y + 50, "@username участника", pt);
            button(g, x + 8, y + 72, W - 16, 17, BLUE, "Добавить", () -> send("tg_add", second.getValue(), ""));
            button(g, x + 8, y + 94, W - 16, 17, 0xFFE5484D, "Покинуть", () -> send("tg_leave", "", ""));
            if (state.getString("type").equals("c")) {
                String link = "tg/" + state.getString("link");
                button(g, x + 8, y + 120, W - 16, 17, ROW, "Копировать " + link,
                        () -> minecraft.keyboardHandler.setClipboard(link));
                if (state.getBoolean("owner"))
                    button(g, x + 8, y + 142, W - 16, 17, ROW, "Напечатать код канала", () -> send("tg_print", "link", ""));
            }
            return;
        }
        if (!viewing.isEmpty()) {
            if (Video.remote() != null)
                g.blit(Video.remote(), x + 26, y + 50, 128, 96, 0, 0, Net.VIDEO_W, Net.VIDEO_H, Net.VIDEO_W, Net.VIDEO_H);
            button(g, x + 8, y + 160, W - 16, 17, BLUE, "Напечатать", () -> send("tg_print", viewing, ""));
            button(g, x + 8, y + 182, W - 16, 17, ROW, "Закрыть", () -> {
                viewing = "";
                Video.forget();
            });
            return;
        }
        if (pollPage) {
            for (int i = 0; i < 6; i++) field(g, poll[i], y + 42 + i * 22, i == 0 ? "Вопрос" : "Ответ " + i, pt);
            button(g, x + 8, y + 180, W - 16, 17, BLUE, "Создать опрос", () -> {
                List<String> options = new ArrayList<>();
                for (int i = 1; i < 6; i++)
                    if (!poll[i].getValue().isBlank()) options.add(poll[i].getValue().replace('|', '/'));
                if (!poll[0].getValue().isBlank() && options.size() >= 2) {
                    send("tg_poll", poll[0].getValue(), String.join("|", options));
                    pollPage = false;
                }
            });
            text(g, "Минимум 2 ответа, максимум 5", y + 202, 0xFFAAB0C0);
            return;
        }

        ListTag messages = state.getList("messages", Tag.TAG_COMPOUND);
        List<Row> rows = new ArrayList<>();
        SimpleDateFormat time = new SimpleDateFormat("HH:mm");
        for (int i = 0; i < messages.size(); i++) {
            CompoundTag m = messages.getCompound(i);
            add(rows, m.getString("from") + "  " + time.format(new Date(m.getLong("time"))), 0xFF7F91A4, null);
            String media = m.getString("media");
            if (!media.isEmpty()) {
                int length = m.getInt("seconds");
                long passed = (System.currentTimeMillis() - playStart) / 1000;
                boolean now = media.equals(playing) && passed <= length;
                add(rows, m.getString("text") + "  " + (now ? clock(Math.min(passed, length)) + " / " : "") + clock(length), BLUE, () -> {
                    playing = media;
                    playStart = System.currentTimeMillis();
                    Video.forget();
                    send("tg_play", media, "");
                });
            } else if (m.getBoolean("isPhoto")) {
                String mid = m.getString("mid");
                add(rows, "[Фото] нажмите, чтобы открыть", BLUE, () -> {
                    viewing = mid;
                    Video.forget();
                    Video.hold = true;
                    send("tg_view", mid, "");
                });
            } else {
                String mid = m.getString("mid"), body = m.getString("text");
                boolean mine = m.getBoolean("mine");
                add(rows, body + (m.getBoolean("edited") ? " (редактировано)" : ""),
                        mid.equals(selected) ? 0xFFFFD166 : 0xFFFFFFFF, () -> {
                    selected = mid;
                    selectedText = body;
                    selectedMine = mine;
                });
            }
            if (m.contains("poll")) {
                CompoundTag p = m.getCompound("poll");
                ListTag options = p.getList("options", Tag.TAG_STRING);
                int[] counts = p.getIntArray("counts");
                int total = 0;
                for (int count : counts) total += count;
                String mid = m.getString("mid");
                for (int o = 0; o < options.size() && o < counts.length; o++) {
                    String choice = String.valueOf(o);
                    String label = (p.getInt("mine") == o ? "[x] " : "[ ] ") + options.getString(o)
                            + " - " + counts[o] + " (" + (total == 0 ? 0 : counts[o] * 100 / total) + "%)";
                    add(rows, label, 0xFF9BE29B, () -> send("tg_vote", mid, choice));
                }
            }
        }
        scroll = Math.min(scroll, Math.max(0, rows.size() - 13));
        int end = rows.size() - scroll, cy = y + 40;
        for (int i = Math.max(0, end - 13); i < end; i++, cy += 10) {
            Row row = rows.get(i);
            g.drawString(font, row.text(), x + 8, cy, row.color(), false);
            if (row.click() != null) hits.add(new Hit(x + 8, cy, W - 16, 10, row.click()));
        }

        long passed = (System.currentTimeMillis() - recordStart) / 1000;
        if (recording.equals("c")) {
            Video.start();
            g.fill(x + 4, y + 38, x + W - 4, y + 177, DARK);
            hits.removeIf(h -> h.y >= y + 38);
            if (Video.preview() != null) circle(g, Video.preview(), x + W / 2 - 48, y + 40);
            text(g, clock(Math.min(passed, 10)) + " / 0:10   осталось " + Math.max(0, 10 - passed) + " с", y + 140, 0xFFE5484D);
            g.fill(x + 8, y + 151, x + 8 + (int) ((W - 16) * Math.min(1F, (System.currentTimeMillis() - recordStart) / 10000F)), y + 154, 0xFFE5484D);
            button(g, x + 8, y + 158, W - 16, 15, ROW, Video.front ? "Камера: фронтальная" : "Камера: задняя", Video::flip);
            text(g, "Зажмите мышь, чтобы крутить головой", y + 200, 0xFFAAB0C0);
        } else {
            Video.stop();
            if (recording.equals("v"))
                text(g, "Запись " + clock(Math.min(passed, 30)) + " / 0:30", y + 168, 0xFFE5484D);
            else if (Video.remote() != null) circle(g, Video.remote(), x + W / 2 - 48, y + 60);
        }
        if (!canWrite) return;
        if (recording.isEmpty()) {
            if (!selected.isEmpty()) {
                button(g, x + 8, y + 179, 74, 15, BLUE, "Копировать", () -> {
                    minecraft.keyboardHandler.setClipboard(selectedText);
                    selected = "";
                });
                if (selectedMine) button(g, x + 85, y + 179, 66, 15, ROW, "Изменить", () -> {
                    editing = selected;
                    first.setValue(selectedText);
                    setFocused(first);
                    selected = "";
                });
                button(g, x + 154, y + 179, 18, 15, ROW, "x", () -> selected = "");
            } else {
                button(g, x + 8, y + 179, 62, 15, ROW, "Голосовое", () -> send("tg_rec", "v", ""));
                button(g, x + 73, y + 179, 50, 15, ROW, "Кружок", () -> send("tg_rec", "c", ""));
                button(g, x + 126, y + 179, 46, 15, ROW, "Фото", () -> {
                    byte[] photo = Video.lastPhoto();
                    if (photo == null) state.putString("note", "Сначала сделайте снимок камерой");
                    else {
                        send("tg_photo", "", "");
                        Net.CHANNEL.send(new Net.VideoUp(photo), PacketDistributor.SERVER.noArg());
                    }
                });
            }
            field(g, first, y + 198, editing.isEmpty() ? "Сообщение, Enter" : "Изменить, Enter", pt);
        } else {
            button(g, x + 8, y + 179, 80, 15, BLUE, "Отправить", () -> send("tg_stop", "", ""));
            button(g, x + 92, y + 179, 80, 15, ROW, "Отмена", () -> send("tg_cancel", "", ""));
        }
    }

    @Override
    public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
        if (state.getString("recording").equals("c") && minecraft.player != null) {
            minecraft.player.turn(dx * 4, dy * 4);
            return true;
        }
        return super.mouseDragged(mouseX, mouseY, button, dx, dy);
    }

    /** Квадратная середина кадра, углы закрашены, получается круг. */
    private void circle(GuiGraphics g, net.minecraft.resources.ResourceLocation picture, int cx, int cy) {
        g.blit(picture, cx, cy, 96, 96, 12, 0, 72, 72, Net.VIDEO_W, Net.VIDEO_H);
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
                    setFocused(null);
                    h.run.run();
                    return true;
                }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        int step = (int) Math.signum(dy);
        scroll = Math.max(0, scroll + (state.getString("open").isEmpty() ? -step : step));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && getFocused() == first && !state.getString("open").isEmpty()) {
            if (editing.isEmpty()) send("tg_send", first.getValue(), "");
            else send("tg_edit", editing, first.getValue());
            editing = "";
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
