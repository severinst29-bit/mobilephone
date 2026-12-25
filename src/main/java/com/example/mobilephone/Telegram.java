package com.example.mobilephone;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import java.security.SecureRandom;
import java.util.*;

/** Внутриигровой мессенджер. Все проверки на сервере. */
final class Telegram {
    private static final class Pending {
        String number, code;
        long sent, expires;
        int tries;
        boolean confirmed;
    }

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final Map<UUID, Pending> PENDING = new HashMap<>();
    private static final Map<UUID, String> OPEN = new HashMap<>();

    static void reset() { PENDING.clear(); OPEN.clear(); }

    static void handle(ServerPlayer p, Net.Action m) {
        PhoneData data = PhoneData.get(p.server);
        UUID id = p.getUUID();
        CompoundTag me = data.player(id);
        String a = m.a().trim(), b = m.b().trim(), note = "";
        boolean registered = !me.getString("tgUser").isEmpty();
        long now = System.currentTimeMillis();
        Pending pending = PENDING.get(id);

        if (m.type().equals("tg_sync")) OPEN.remove(id);
        else if (!registered) {
            switch (m.type()) {
                case "tg_number" -> {
                    if (pending != null && now - pending.sent < 60_000) note = "Новый код можно получить через минуту";
                    else if (!a.matches("[0-9]{1,12}")) note = "Только цифры, до 12";
                    else if (find(data, "tgNumber", a) != null) note = "Номер занят";
                    else {
                        pending = new Pending();
                        pending.number = a;
                        pending.code = String.format("%04d", RANDOM.nextInt(10000));
                        pending.sent = now;
                        pending.expires = now + 120_000;
                        PENDING.put(id, pending);
                        p.sendSystemMessage(Component.literal("[Telegram] Ваш код: " + pending.code));
                        note = "Код отправлен в чат игры";
                    }
                }
                case "tg_code" -> {
                    if (pending == null || now > pending.expires || pending.tries >= 3) note = "Код недействителен";
                    else if (pending.code.equals(a)) pending.confirmed = true;
                    else { pending.tries++; note = "Неверный код"; }
                }
                case "tg_profile" -> {
                    String user = a.toLowerCase(Locale.ROOT);
                    if (pending == null || !pending.confirmed) note = "Сначала подтвердите номер";
                    else if (!user.matches("[a-z0-9_]{3,16}")) note = "Юзернейм: 3-16, a-z, 0-9, _";
                    else if (find(data, "tgUser", user) != null) note = "Юзернейм занят";
                    else if (find(data, "tgNumber", pending.number) != null) note = "Номер уже заняли";
                    else if (b.isEmpty() || b.length() > 24) note = "Имя: от 1 до 24 символов";
                    else {
                        me.putString("tgNumber", pending.number);
                        me.putString("tgUser", user);
                        me.putString("tgName", b);
                        PENDING.remove(id);
                    }
                }
                default -> {}
            }
        } else {
            String open = OPEN.getOrDefault(id, "");
            CompoundTag chat = member(data, open, id) ? data.chats.getCompound(open) : null;
            switch (m.type()) {
                case "tg_open" -> { if (member(data, a, id)) OPEN.put(id, a); else OPEN.remove(id); }
                case "tg_name" -> { if (!a.isEmpty() && a.length() <= 24) me.putString("tgName", a); }
                case "tg_dm" -> {
                    String query = a.startsWith("@") ? a.substring(1).toLowerCase(Locale.ROOT) : a;
                    UUID other = find(data, "tgUser", query);
                    if (other == null) other = find(data, "tgNumber", query);
                    if (other == null || other.equals(id)) note = "Пользователь не найден";
                    else {
                        String key = id.compareTo(other) < 0 ? id + ":" + other : other + ":" + id;
                        if (!data.chats.contains(key)) {
                            CompoundTag c = create("p", "", id);
                            c.getCompound("members").putBoolean(other.toString(), true);
                            data.chats.put(key, c);
                        }
                        OPEN.put(id, key);
                    }
                }
                case "tg_new" -> {
                    if (b.isEmpty() || b.length() > 24) note = "Введите название";
                    else {
                        String key = UUID.randomUUID().toString();
                        data.chats.put(key, create(a.equals("c") ? "c" : "g", b, id));
                        OPEN.put(id, key);
                    }
                }
                case "tg_add" -> {
                    UUID other = find(data, "tgUser", a.replace("@", "").toLowerCase(Locale.ROOT));
                    if (chat == null || chat.getString("type").equals("p")) note = "Это не группа";
                    else if (!chat.getString("owner").equals(id.toString())) note = "Добавляет только создатель";
                    else if (other == null) note = "Пользователь не найден";
                    else {
                        chat.getCompound("members").putBoolean(other.toString(), true);
                        note = "Участник добавлен";
                        push(p, data, other, "");
                    }
                }
                case "tg_leave" -> {
                    if (chat != null && !chat.getString("type").equals("p")) {
                        chat.getCompound("members").remove(id.toString());
                        OPEN.remove(id);
                    }
                }
                case "tg_send" -> {
                    if (chat == null || a.isEmpty()) break;
                    if (chat.getString("type").equals("c") && !chat.getString("owner").equals(id.toString())) {
                        note = "В канал пишет только автор";
                        break;
                    }
                    ListTag messages = chat.getList("messages", Tag.TAG_COMPOUND);
                    CompoundTag msg = new CompoundTag();
                    msg.putString("from", me.getString("tgName"));
                    msg.putString("text", a);
                    msg.putLong("time", now);
                    messages.add(msg);
                    while (messages.size() > 100) messages.remove(0);
                    chat.put("messages", messages);
                    chat.putLong("updated", now);
                    for (String key : chat.getCompound("members").getAllKeys()) {
                        UUID other = UUID.fromString(key);
                        if (!other.equals(id))
                            push(p, data, other, open.equals(OPEN.get(other)) ? "" : me.getString("tgName") + ": " + a);
                    }
                }
                default -> {}
            }
        }
        data.setDirty();
        send(p, data, note, "");
    }

    private static CompoundTag create(String type, String title, UUID owner) {
        CompoundTag chat = new CompoundTag(), members = new CompoundTag();
        members.putBoolean(owner.toString(), true);
        chat.putString("type", type);
        chat.putString("title", title);
        chat.putString("owner", owner.toString());
        chat.put("members", members);
        chat.putLong("updated", System.currentTimeMillis());
        return chat;
    }

    private static boolean member(PhoneData data, String key, UUID id) {
        return data.chats.contains(key) && data.chats.getCompound(key).getCompound("members").contains(id.toString());
    }

    private static UUID find(PhoneData data, String field, String value) {
        if (value.isEmpty()) return null;
        for (String key : data.players().getAllKeys())
            if (data.players().getCompound(key).getString(field).equals(value)) return UUID.fromString(key);
        return null;
    }

    private static void push(ServerPlayer from, PhoneData data, UUID to, String alert) {
        ServerPlayer target = from.server.getPlayerList().getPlayer(to);
        if (target != null) send(target, data, "", alert);
    }

    private static String title(PhoneData data, CompoundTag chat, UUID viewer) {
        if (!chat.getString("type").equals("p")) return chat.getString("title");
        for (String key : chat.getCompound("members").getAllKeys())
            if (!key.equals(viewer.toString())) return data.player(UUID.fromString(key)).getString("tgName");
        return "Чат";
    }

    private static void send(ServerPlayer p, PhoneData data, String note, String alert) {
        UUID id = p.getUUID();
        CompoundTag me = data.player(id), tg = new CompoundTag();
        Pending pending = PENDING.get(id);
        String step = !me.getString("tgUser").isEmpty() ? "main"
                : pending == null ? "number" : pending.confirmed ? "profile" : "code";
        tg.putString("step", step);
        if (pending != null) tg.putString("pendingNumber", pending.number);
        tg.putString("note", note);
        tg.putString("alert", alert);
        tg.putString("user", me.getString("tgUser"));
        tg.putString("name", me.getString("tgName"));
        tg.putString("number", me.getString("tgNumber"));

        List<String> keys = new ArrayList<>();
        for (String key : data.chats.getAllKeys())
            if (member(data, key, id)) keys.add(key);
        keys.sort(Comparator.comparingLong((String k) -> data.chats.getCompound(k).getLong("updated")).reversed());
        ListTag list = new ListTag();
        for (String key : keys.subList(0, Math.min(50, keys.size()))) {
            CompoundTag chat = data.chats.getCompound(key), row = new CompoundTag();
            row.putString("id", key);
            row.putString("type", chat.getString("type"));
            row.putString("title", title(data, chat, id));
            list.add(row);
        }
        tg.put("chats", list);

        String open = OPEN.getOrDefault(id, "");
        if (member(data, open, id)) {
            CompoundTag chat = data.chats.getCompound(open);
            ListTag all = chat.getList("messages", Tag.TAG_COMPOUND), last = new ListTag();
            for (int i = Math.max(0, all.size() - 30); i < all.size(); i++) last.add(all.getCompound(i).copy());
            tg.putString("open", open);
            tg.putString("title", title(data, chat, id));
            tg.putString("type", chat.getString("type"));
            tg.putBoolean("canWrite", !chat.getString("type").equals("c") || chat.getString("owner").equals(id.toString()));
            tg.put("messages", last);
        }
        CompoundTag root = new CompoundTag();
        root.put("tg", tg);
        Net.CHANNEL.send(new Net.Sync(root), PacketDistributor.PLAYER.with(p));
    }
}
