package com.example.mobilephone.client;

import com.example.mobilephone.Net;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraftforge.network.PacketDistributor;
import java.text.SimpleDateFormat;
import java.util.*;

public class PhoneScreen extends Screen {
    private static final int W = 144, H = 232;
    private static final int GREEN = 0xFF30C75E, RED = 0xFFE5484D, BLUE = 0xFF3B7BF6, GRAY = 0xFF3A3D4A;

    private record Hit(int x, int y, int w, int h, Runnable run) {}
    private final List<Hit> hits = new ArrayList<>();
    private EditBox first, second;
    private String page = "home", selected = "";
    private int x, y, mx, my, scroll;
    private long opened = System.currentTimeMillis(), closing;
    private boolean confirmDelete;
    private final List<Integer> tune = new ArrayList<>();

    public PhoneScreen() { super(Component.literal("Phone")); }

    @Override
    protected void init() {
        x = (width - W) / 2;
        y = (height - H) / 2;
        first = box(first, y + 42);
        second = box(second, y + 62);
    }

    private EditBox box(EditBox old, int by) {
        EditBox box = new EditBox(font, x + 16, by, W - 32, 14, Component.empty());
        box.setMaxLength(100);
        if (old != null) box.setValue(old.getValue());
        box.visible = false;
        return addWidget(box);
    }

    private static void send(String type, String a, String b) {
        Net.CHANNEL.send(new Net.Action(type, a, b), PacketDistributor.SERVER.noArg());
    }

    private void go(String next) {
        page = next;
        scroll = 0;
        confirmDelete = false;
        first.setValue("");
        second.setValue("");
        setFocused(null);
        Tunes.stop();
        if (next.equals("piano")) {
            tune.clear();
            for (int n : Tunes.parse(ClientPhone.state.getString("melody"))) tune.add(n);
        }
    }

    private static void round(GuiGraphics g, int x, int y, int w, int h, int color) {
        g.fill(x + 3, y, x + w - 3, y + h, color);
        g.fill(x + 1, y + 1, x + w - 1, y + h - 1, color);
        g.fill(x, y + 3, x + w, y + h - 3, color);
    }

    private void button(GuiGraphics g, int bx, int by, int w, int h, int color, String label, Runnable run) {
        boolean over = mx >= bx && mx < bx + w && my >= by && my < by + h;
        round(g, bx, by, w, h, color);
        if (over) round(g, bx, by, w, h, 0x30FFFFFF);
        center(g, label, bx + w / 2, by + (h - 8) / 2, 0xFFFFFFFF);
        hits.add(new Hit(bx, by, w, h, run));
    }

    private void center(GuiGraphics g, String s, int cx, int cy, int color) {
        String t = font.plainSubstrByWidth(s, W - 20);
        g.drawString(font, t, cx - font.width(t) / 2, cy, color, false);
    }

    private void field(GuiGraphics g, EditBox box, String hint, int mouseX, int mouseY, float pt) {
        box.visible = true;
        box.setHint(Component.literal(hint));
        round(g, box.getX() - 4, box.getY() - 4, box.getWidth() + 8, 16, 0xFF000000);
        box.setBordered(false);
        box.render(g, mouseX, mouseY, pt);
    }

    @Override
    public void render(GuiGraphics g, int mouseX, int mouseY, float pt) {
        long now = System.currentTimeMillis();
        float t = Math.min(1F, (now - opened) / 200F);
        if (closing != 0) {
            t = 1F - (now - closing) / 150F;
            if (t <= 0) { super.onClose(); return; }
        }
        float ease = 1F - (1F - t) * (1F - t);
        mx = mouseX;
        my = mouseY;
        hits.clear();
        Video.capture();
        first.visible = second.visible = false;
        g.fill(0, 0, width, height, 0x60000000);
        g.pose().pushPose();
        g.pose().translate(0, (1F - ease) * (height - y), 0);

        round(g, x - 5, y - 5, W + 10, H + 10, 0xFF0B0B0F);
        g.fillGradient(x, y, x + W, y + H, 0xFF1D2340, 0xFF12141C);
        round(g, x + W / 2 - 22, y - 2, 44, 9, 0xFF0B0B0F);
        g.drawString(font, new SimpleDateFormat("HH:mm").format(new Date()), x + 6, y + 4, 0xFFFFFFFF, false);

        CompoundTag s = ClientPhone.state, call = s.getCompound("call");
        if (!call.isEmpty()) drawCall(g, call, mouseX, mouseY, pt);
        else if (s.getString("number").isEmpty()) drawRegister(g, mouseX, mouseY, pt);
        else drawPage(g, s, mouseX, mouseY, pt);

        if (now < ClientPhone.toastUntil) {
            round(g, x + 6, y + 14, W - 12, 16, 0xF0FFFFFF);
            center(g, ClientPhone.toast, x + W / 2, y + 18, 0xFF111111);
        }
        g.pose().popPose();
    }

    private void drawRegister(GuiGraphics g, int mouseX, int mouseY, float pt) {
        center(g, "Ваш новый номер", x + W / 2, y + 26, 0xFFFFFFFF);
        field(g, first, "Только цифры", mouseX, mouseY, pt);
        button(g, x + 12, y + 66, W - 24, 20, BLUE, "Зарегистрировать", () -> send("register", first.getValue(), ""));
    }

    private void drawCall(GuiGraphics g, CompoundTag call, int mouseX, int mouseY, float pt) {
        String state = call.getString("state");
        net.minecraft.resources.ResourceLocation remote = Video.remote();
        boolean video = state.equals("active") && remote != null;
        if (video) {
            g.blit(remote, x + 8, y + 30, 128, 96, 0, 0, Net.VIDEO_W, Net.VIDEO_H, Net.VIDEO_W, Net.VIDEO_H);
        } else {
            center(g, state.equals("in") ? "Входящий вызов" : state.equals("out") ? "Вызываем..." : "Разговор",
                    x + W / 2, y + 32, 0xFFAAB0C0);
            center(g, call.getString("name"), x + W / 2, y + 46, 0xFFFFFFFF);
            center(g, call.getString("number"), x + W / 2, y + 58, 0xFFAAB0C0);
        }
        if (state.equals("in")) {
            button(g, x + 14, y + 176, 54, 26, GREEN, "Принять", () -> send("accept", "", ""));
            button(g, x + 76, y + 176, 54, 26, RED, "Отклонить", () -> send("decline", "", ""));
            return;
        }
        if (state.equals("active")) {
            boolean voice = call.getBoolean("voice");
            center(g, voice ? "Микрофон: говорите" : "Голос недоступен", x + W / 2, y + 20, voice ? GREEN : RED);
            ListTag chat = call.getList("chat", Tag.TAG_STRING);
            List<net.minecraft.util.FormattedCharSequence> lines = new ArrayList<>();
            for (int i = 0; i < chat.size(); i++)
                lines.addAll(font.split(Component.literal(chat.getString(i)), W - 16));
            int cy = y + (video ? 130 : 74);
            int rows = video ? 4 : 9;
            for (int i = Math.max(0, lines.size() - rows); i < lines.size(); i++, cy += 10)
                g.drawString(font, lines.get(i), x + 8, cy, 0xFFFFFFFF, false);
            first.setY(y + 176);
            field(g, first, "Сообщение, Enter", mouseX, mouseY, pt);
        }
        if (state.equals("active")) {
            button(g, x + 4, y + 198, 44, 18, Video.on ? GREEN : GRAY, "Камера", () -> {
                if (Video.on) Video.stop();
                else Video.start();
            });
            if (Video.on) button(g, x + 50, y + 198, 44, 18, BLUE, Video.front ? "Задн." : "Фронт", Video::flip);
            button(g, x + 96, y + 198, 44, 18, RED, "Стоп", () -> send("hangup", "", ""));
        } else {
            button(g, x + 40, y + 198, 64, 18, RED, "Завершить", () -> send("hangup", "", ""));
        }
    }

    private void drawPage(GuiGraphics g, CompoundTag s, int mouseX, int mouseY, float pt) {
        first.setY(y + 42);
        CompoundTag contacts = s.getCompound("contacts"), blocked = s.getCompound("blocked");
        switch (page) {
            case "contacts" -> {
                title(g, "Контакты");
                field(g, first, "Номер", mouseX, mouseY, pt);
                field(g, second, "Имя (необязательно)", mouseX, mouseY, pt);
                button(g, x + 12, y + 80, W - 24, 16, GREEN, "+ Добавить", () -> send("add_contact", first.getValue(), second.getValue()));
                List<String> keys = new ArrayList<>(contacts.getAllKeys());
                Collections.sort(keys);
                list(g, keys, 100, 5, n -> contacts.getCompound(n).getString("name") + " · " + n, n -> {
                    selected = n;
                    go("contact");
                });
            }
            case "contact" -> {
                if (!contacts.contains(selected)) { go("contacts"); return; }
                title(g, contacts.getCompound(selected).getString("name") + " · " + selected);
                field(g, first, "Новое имя", mouseX, mouseY, pt);
                button(g, x + 12, y + 62, W - 24, 18, GRAY, "Переименовать", () -> send("rename", selected, first.getValue()));
                button(g, x + 12, y + 86, W - 24, 22, GREEN, "Позвонить", () -> send("call", selected, ""));
                boolean is = blocked.contains(selected);
                button(g, x + 12, y + 114, W - 24, 20, GRAY, is ? "Разблокировать" : "Заблокировать",
                        () -> send(is ? "unblock" : "block", selected, ""));
                button(g, x + 12, y + 140, W - 24, 20, RED, "Удалить контакт", () -> send("remove_contact", selected, ""));
            }
            case "calls" -> {
                title(g, "Звонки");
                field(g, first, "Набрать номер", mouseX, mouseY, pt);
                button(g, x + 12, y + 62, W - 24, 18, GREEN, "Позвонить", () -> send("call", first.getValue(), ""));
                ListTag h = s.getList("history", Tag.TAG_COMPOUND);
                SimpleDateFormat date = new SimpleDateFormat("dd.MM HH:mm");
                int max = Math.max(0, h.size() - 4);
                scroll = Math.min(scroll, max);
                for (int i = scroll, cy = y + 86; i < Math.min(h.size(), scroll + 4); i++, cy += 30) {
                    CompoundTag e = h.getCompound(i);
                    round(g, x + 8, cy, W - 16, 28, 0x40FFFFFF);
                    center(g, e.getString("name") + " · " + e.getString("number"), x + W / 2, cy + 4, 0xFFFFFFFF);
                    center(g, e.getString("type") + " " + date.format(new Date(e.getLong("time"))), x + W / 2, cy + 16,
                            e.getString("type").equals("Пропущенный") ? RED : 0xFFAAB0C0);
                    String number = e.getString("number");
                    hits.add(new Hit(x + 8, cy, W - 16, 28, () -> send("call", number, "")));
                }
            }
            case "settings" -> {
                title(g, "Настройки");
                center(g, "Мой номер: " + s.getString("number"), x + W / 2, y + 34, 0xFFAAB0C0);
                button(g, x + 12, y + 50, W - 24, 20, GRAY, "Звук: " + (s.getBoolean("mute") ? "выкл" : "вкл"), () -> send("sound", "", ""));
                button(g, x + 12, y + 74, W - 24, 20, GRAY, "Уведомления: " + (s.getBoolean("quiet") ? "выкл" : "вкл"), () -> send("notify", "", ""));
                button(g, x + 12, y + 98, W - 24, 20, GRAY, "Чёрный список", () -> go("blocked"));
                button(g, x + 12, y + 122, W - 24, 20, GRAY, "Очистить историю", () -> send("clear_history", "", ""));
                button(g, x + 12, y + 156, W - 24, 20, RED, confirmDelete ? "Точно удалить?" : "Удалить номер", () -> {
                    if (confirmDelete) { send("delete_number", "", ""); go("home"); }
                    else confirmDelete = true;
                });
            }
            case "blocked" -> {
                title(g, "Нажмите, чтобы разблокировать");
                List<String> keys = new ArrayList<>(blocked.getAllKeys());
                Collections.sort(keys);
                list(g, keys, 36, 8, n -> n, n -> send("unblock", n, ""));
            }
            case "sounds" -> {
                title(g, "Звонок");
                for (int i = 0; i < Tunes.RINGS.length; i++) {
                    int index = i;
                    button(g, x + 12, y + 32 + i * 18, W - 24, 16, s.getInt("ring") == i ? GREEN : GRAY, Tunes.RINGS[i], () -> {
                        send("ring", String.valueOf(index), "");
                        Tunes.ring(index, s.getString("melody"));
                    });
                }
                center(g, "Сообщения", x + W / 2, y + 112, 0xFFFFFFFF);
                for (int i = 0; i < 3; i++) {
                    int index = i;
                    button(g, x + 12 + i * 42, y + 124, 36, 18, s.getInt("note") == i ? GREEN : GRAY, String.valueOf(i + 1), () -> {
                        send("note", String.valueOf(index), "");
                        Tunes.notification(index);
                    });
                }
                button(g, x + 12, y + 156, W - 24, 22, BLUE, "Сделать на пианино", () -> go("piano"));
            }
            case "piano" -> {
                title(g, "Пианино: " + tune.size() + "/32");
                int[] white = {6, 8, 10, 11, 13, 15, 17, 18};
                for (int i = 0; i < white.length; i++) key(g, x + 8 + i * 16, y + 34, 15, 70, 0xFFEEEEEE, white[i]);
                int[] black = {7, 9, -1, 12, 14, 16};
                for (int i = 0; i < black.length; i++)
                    if (black[i] >= 0) key(g, x + 18 + i * 16, y + 34, 11, 42, 0xFF000000, black[i]);
                button(g, x + 12, y + 112, W - 24, 18, GRAY, "Пауза", () -> add(-1));
                button(g, x + 12, y + 134, W - 24, 18, GRAY, "Стереть ноту", () -> {
                    if (!tune.isEmpty()) tune.remove(tune.size() - 1);
                });
                button(g, x + 12, y + 156, W - 24, 18, BLUE, "Слушать",
                        () -> Tunes.play(tune.stream().mapToInt(Integer::intValue).toArray()));
                button(g, x + 12, y + 178, W - 24, 18, GREEN, "Сохранить как звонок", () -> {
                    if (!tune.isEmpty())
                        send("melody", String.join(",", tune.stream().map(String::valueOf).toList()), "");
                });
            }
            default -> {
                center(g, "Мой номер: " + s.getString("number"), x + W / 2, y + 36, 0xFFAAB0C0);
                icon(g, x + 12, GREEN, "☎", "Звонки", "calls");
                icon(g, x + 56, BLUE, "☺", "Контакты", "contacts");
                icon(g, x + 100, GRAY, "⚙", "Настр.", "settings");
                button(g, x + 12, y + 118, W - 24, 22, 0xFF8B5CF6, "♪ Звуки и пианино", () -> go("sounds"));
                button(g, x + 12, y + 146, W - 24, 22, 0xFF0EA5A4, "Камера", () -> minecraft.setScreen(new CameraScreen()));
                button(g, x + 12, y + 174, W - 24, 22, 0xFF2AABEE, "Telegram", () -> minecraft.setScreen(new TelegramScreen()));
                button(g, x + 12, y + 199, 58, 15, 0xFFDB2777, "Музыка", () -> minecraft.setScreen(new MusicScreen()));
                button(g, x + 74, y + 199, 58, 15, 0xFF111111, "TikTok", () -> minecraft.setScreen(new TikTokScreen()));
            }
        }
        button(g, x + W / 2 - 24, y + H - 16, 48, 12, 0x60FFFFFF, "—", () -> go("home"));
    }

    private void icon(GuiGraphics g, int ix, int color, String glyph, String label, String target) {
        button(g, ix, y + 60, 32, 32, color, glyph, () -> go(target));
        center(g, label, ix + 16, y + 96, 0xFFFFFFFF);
    }

    private void key(GuiGraphics g, int kx, int ky, int w, int h, int color, int note) {
        button(g, kx, ky, w, h, color, "", () -> {
            Tunes.note(note);
            add(note);
        });
    }

    private void add(int note) {
        if (tune.size() < 32) tune.add(note);
    }

    private void title(GuiGraphics g, String text) {
        center(g, text, x + W / 2, y + 20, 0xFFFFFFFF);
    }

    private void list(GuiGraphics g, List<String> keys, int top, int rows,
                      java.util.function.Function<String, String> label, java.util.function.Consumer<String> click) {
        scroll = Math.min(scroll, Math.max(0, keys.size() - rows));
        for (int i = scroll, cy = y + top; i < Math.min(keys.size(), scroll + rows); i++, cy += 22) {
            String key = keys.get(i);
            button(g, x + 8, cy, W - 16, 20, 0x40FFFFFF, label.apply(key), () -> click.accept(key));
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int btn) {
        if (btn == 0 && closing == 0) {
            List<Hit> top = new ArrayList<>(hits);
            Collections.reverse(top);
            for (Hit h : top) {
                if (mouseX >= h.x && mouseX < h.x + h.w && mouseY >= h.y && mouseY < h.y + h.h) {
                    setFocused(null);
                    h.run.run();
                    return true;
                }
            }
        }
        return super.mouseClicked(mouseX, mouseY, btn);
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double dx, double dy) {
        scroll = Math.max(0, scroll - (int) Math.signum(dy));
        return true;
    }

    @Override
    public boolean keyPressed(int key, int scan, int mods) {
        if ((key == 257 || key == 335) && getFocused() == first
                && ClientPhone.state.getCompound("call").getString("state").equals("active")) {
            send("msg", first.getValue(), "");
            first.setValue("");
            return true;
        }
        return super.keyPressed(key, scan, mods);
    }

    @Override
    public void removed() {
        Tunes.stop();
        Video.stop();
    }

    @Override
    public void onClose() {
        if (closing == 0) closing = System.currentTimeMillis();
    }

    @Override
    public boolean isPauseScreen() { return false; }
}
