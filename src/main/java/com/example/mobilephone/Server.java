package com.example.mobilephone;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import java.util.*;

/** Вся логика и проверки выполняются здесь, на сервере. */
public final class Server {
    private static final int TIMEOUT = 30 * 20;

    private static final class Call {
        final UUID from, to;
        boolean active, voice;
        int ticks;
        final ListTag chat = new ListTag();
        Call(UUID from, UUID to) { this.from = from; this.to = to; }
        UUID other(UUID id) { return id.equals(from) ? to : from; }
    }

    private static final Map<UUID, Call> CALLS = new HashMap<>();

    static void reset() { Telegram.reset(); TikTok.reset(); CALLS.clear(); LAST_FRAME.clear(); }

    private static final Map<UUID, Long> LAST_FRAME = new HashMap<>();

    /** Кадр получает только собеседник в принятом вызове, не чаще ~6 раз в секунду. */
    static void video(ServerPlayer p, byte[] data) {
        if (data.length == Net.FRAME && TikTok.frame(p.getUUID(), data)) return;
        if (data.length == Net.FRAME && (Telegram.frame(p, data) || Telegram.frame(p.getUUID(), data))) return;
        Call c = CALLS.get(p.getUUID());
        if (c == null || !c.active || data.length != Net.FRAME) return;
        long now = System.currentTimeMillis();
        if (now - LAST_FRAME.getOrDefault(p.getUUID(), 0L) < 150) return;
        LAST_FRAME.put(p.getUUID(), now);
        ServerPlayer other = p.server.getPlayerList().getPlayer(c.other(p.getUUID()));
        if (other != null) Net.CHANNEL.send(new Net.VideoDown(data), PacketDistributor.PLAYER.with(other));
    }

    static void handle(ServerPlayer p, Net.Action m) {
        if (!PhoneItem.has(p)) return;
        if (m.type().startsWith("tt_")) { TikTok.handle(p, m); return; }
        if (m.type().startsWith("tg_")) { Telegram.handle(p, m); return; }
        PhoneData data = PhoneData.get(p.server);
        CompoundTag me = data.player(p.getUUID());
        String toast = "";
        String a = m.a().trim(), b = m.b().trim();
        if (b.length() > 24) b = b.substring(0, 24);

        switch (m.type()) {
            case "register" -> {
                if (!me.getString("number").isEmpty()) toast = "Сначала удалите старый номер";
                else if (!a.matches("[0-9]{1,12}")) toast = "Только цифры, от 1 до 12";
                else if (data.owner(a) != null) toast = "Этот номер уже занят";
                else { me.putString("number", a); toast = "Номер зарегистрирован"; }
            }
            case "delete_number" -> {
                end(p.server, p.getUUID(), "hangup");
                me.remove("number");
                toast = "Номер освобождён";
            }
            case "add_contact" -> {
                UUID id = data.owner(a);
                CompoundTag contacts = me.getCompound("contacts");
                if (id == null) toast = "Такого номера не существует";
                else if (id.equals(p.getUUID())) toast = "Это ваш номер";
                else if (contacts.contains(a)) toast = "Контакт уже добавлен";
                else {
                    CompoundTag c = new CompoundTag();
                    c.putUUID("id", id);
                    c.putString("name", b.isEmpty() ? data.player(id).getString("name") : b);
                    contacts.put(a, c);
                    me.put("contacts", contacts);
                    toast = "Контакт добавлен";
                }
            }
            case "rename" -> {
                CompoundTag contacts = me.getCompound("contacts");
                if (contacts.contains(a) && !b.isEmpty()) {
                    contacts.getCompound(a).putString("name", b);
                    toast = "Имя изменено";
                }
            }
            case "remove_contact" -> { me.getCompound("contacts").remove(a); toast = "Контакт удалён"; }
            case "block" -> {
                UUID id = data.owner(a);
                if (id != null && !id.equals(p.getUUID())) {
                    CompoundTag blocked = me.getCompound("blocked");
                    blocked.putUUID(a, id);
                    me.put("blocked", blocked);
                    end(p.server, p.getUUID(), "hangup");
                    toast = "Номер заблокирован";
                } else toast = "Такого номера не существует";
            }
            case "unblock" -> { me.getCompound("blocked").remove(a); toast = "Номер разблокирован"; }
            case "clear_history" -> { me.remove("history"); toast = "История очищена"; }
            case "sound" -> me.putBoolean("mute", !me.getBoolean("mute"));
            case "notify" -> me.putBoolean("quiet", !me.getBoolean("quiet"));
            case "ring" -> { if (a.matches("[0-3]")) me.putInt("ring", Integer.parseInt(a)); }
            case "note" -> { if (a.matches("[0-2]")) me.putInt("note", Integer.parseInt(a)); }
            case "melody" -> {
                if (a.matches("(-1|[0-9]{1,2})(,(-1|[0-9]{1,2})){0,31}")) {
                    me.putString("melody", a);
                    me.putInt("ring", 3);
                    toast = "Мелодия сохранена";
                }
            }
            case "call" -> toast = call(p, data, a);
            case "accept" -> {
                Call c = CALLS.get(p.getUUID());
                if (c != null && !c.active && c.to.equals(p.getUUID())) {
                    c.active = true;
                    c.voice = Voice.HOOK[0] != null && Voice.HOOK[0].join(c.from, c.to);
                    log(data, c.from, c.to, "Исходящий");
                    log(data, c.to, c.from, "Входящий");
                    notify(p.server, c.from, "Вызов принят");
                }
            }
            case "decline" -> end(p.server, p.getUUID(), "decline");
            case "hangup" -> end(p.server, p.getUUID(), "hangup");
            case "msg" -> {
                Call c = CALLS.get(p.getUUID());
                String text = m.a().trim();
                if (c != null && c.active && !text.isEmpty()) {
                    c.chat.add(StringTag.valueOf(p.getGameProfile().getName() + ": " + text));
                    while (c.chat.size() > 30) c.chat.remove(0);
                    notify(p.server, c.other(p.getUUID()), "");
                }
            }
            default -> {}
        }
        data.setDirty();
        sync(p, toast, false);
    }

    private static String call(ServerPlayer p, PhoneData data, String number) {
        if (data.player(p.getUUID()).getString("number").isEmpty()) return "Сначала зарегистрируйте номер";
        if (CALLS.containsKey(p.getUUID())) return "Вы уже в вызове";
        UUID id = data.owner(number);
        if (id == null) return "Такого номера не существует";
        if (id.equals(p.getUUID())) return "Нельзя позвонить себе";
        CompoundTag blocked = data.player(id).getCompound("blocked");
        for (String key : blocked.getAllKeys())
            if (blocked.getUUID(key).equals(p.getUUID())) {
                log(data, p.getUUID(), id, "Отклонённый");
                return "Вызов отклонён";
            }
        ServerPlayer target = p.server.getPlayerList().getPlayer(id);
        if (target == null) return "Абонент не в сети";
        if (CALLS.containsKey(id)) return "Абонент занят";
        Call c = new Call(p.getUUID(), id);
        CALLS.put(c.from, c);
        CALLS.put(c.to, c);
        notify(p.server, id, "Входящий вызов");
        return "";
    }

    /** reason: decline, hangup, timeout */
    private static void end(MinecraftServer server, UUID who, String reason) {
        Call c = CALLS.get(who);
        if (c == null) return;
        CALLS.remove(c.from);
        CALLS.remove(c.to);
        if (c.voice) Voice.HOOK[0].leave(c.from, c.to);
        PhoneData data = PhoneData.get(server);
        String text = "Вызов завершён";
        if (!c.active) {
            boolean declined = reason.equals("decline") && who.equals(c.to);
            log(data, c.from, c.to, declined ? "Отклонённый" : "Исходящий");
            log(data, c.to, c.from, declined ? "Отклонённый" : "Пропущенный");
            if (declined) text = "Вызов отклонён";
            else if (reason.equals("timeout")) text = "Нет ответа";
        }
        notify(server, c.from, text);
        notify(server, c.to, text);
    }

    private static void log(PhoneData data, UUID owner, UUID other, String type) {
        CompoundTag me = data.player(owner), e = new CompoundTag();
        ListTag list = me.getList("history", Tag.TAG_COMPOUND);
        e.putString("type", type);
        e.putString("name", data.player(other).getString("name"));
        e.putString("number", data.player(other).getString("number"));
        e.putLong("time", System.currentTimeMillis());
        list.add(0, e);
        while (list.size() > 50) list.remove(list.size() - 1);
        me.put("history", list);
        data.setDirty();
    }

    static void tick(MinecraftServer server) {
        Telegram.tick(server);
        TikTok.tick(server);
        for (Call c : new HashSet<>(CALLS.values()))
            if (!c.active && ++c.ticks >= TIMEOUT) end(server, c.from, "timeout");
    }

    static void disconnect(ServerPlayer p) { Telegram.cancel(p.getUUID()); TikTok.cancel(p.getUUID()); end(p.server, p.getUUID(), "hangup"); }

    private static void notify(MinecraftServer server, UUID id, String toast) {
        ServerPlayer p = server.getPlayerList().getPlayer(id);
        if (p != null) sync(p, toast, false, true);
    }

    static void sync(ServerPlayer p, String toast, boolean open) { sync(p, toast, open, false); }

    private static void sync(ServerPlayer p, String toast, boolean open, boolean beep) {
        PhoneData data = PhoneData.get(p.server);
        CompoundTag tag = data.player(p.getUUID()).copy();
        tag.putString("toast", toast);
        tag.putBoolean("open", open);
        tag.putBoolean("beep", beep);
        Call c = CALLS.get(p.getUUID());
        if (c != null) {
            CompoundTag other = data.player(c.other(p.getUUID())), call = new CompoundTag();
            call.putString("state", c.active ? "active" : c.from.equals(p.getUUID()) ? "out" : "in");
            call.putString("name", other.getString("name"));
            call.putString("number", other.getString("number"));
            call.put("chat", c.chat.copy());
            call.putBoolean("voice", c.voice);
            tag.put("call", call);
        }
        Net.CHANNEL.send(new Net.Sync(tag), PacketDistributor.PLAYER.with(p));
    }
}
