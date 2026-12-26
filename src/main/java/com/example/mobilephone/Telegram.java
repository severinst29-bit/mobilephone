package com.example.mobilephone;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraftforge.network.PacketDistributor;
import java.security.SecureRandom;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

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

    /** Голосовые и кружки живут в памяти до перезапуска сервера. */
    private static final class Media {
        String chat;
        final boolean circle;
        final long started = System.currentTimeMillis();
        final List<byte[]> audio = new CopyOnWriteArrayList<>(), frames = new ArrayList<>();
        Media(boolean circle) { this.circle = circle; }
    }

    private static final Map<UUID, Media> RECORDING = new ConcurrentHashMap<>();
    private static final Map<String, Media> MEDIA = new LinkedHashMap<>();
    private static final Map<UUID, Iterator<byte[]>> PLAYING = new HashMap<>();
    private static int ticks;
    private static final Map<UUID, String> PHOTO = new HashMap<>();

    static void reset() {
        PENDING.clear(); OPEN.clear(); RECORDING.clear(); MEDIA.clear(); PLAYING.clear(); PHOTO.clear();
    }

    static void cancel(UUID id) { RECORDING.remove(id); PLAYING.remove(id); }

    /** Вызывается из потока голосового чата. */
    static boolean mic(UUID id, byte[] opus) {
        Media r = RECORDING.get(id);
        if (r == null) return false;
        if (r.audio.size() < 1500) r.audio.add(opus.clone());
        return true;
    }

    static boolean frame(ServerPlayer p, byte[] frame) {
        String target = PHOTO.remove(p.getUUID());
        if (target == null) return false;
        PhoneData data = PhoneData.get(p.server);
        if (member(data, target, p.getUUID())) {
            String note = post(p, data, target, "[Фото]", "", 0, null);
            if (note.isEmpty()) {
                ListTag messages = data.chats.getCompound(target).getList("messages", Tag.TAG_COMPOUND);
                messages.getCompound(messages.size() - 1).putByteArray("photo", frame);
                data.setDirty();
            }
            send(p, data, note, "");
        }
        return true;
    }

    private static CompoundTag message(CompoundTag chat, String mid) {
        ListTag messages = chat.getList("messages", Tag.TAG_COMPOUND);
        for (int i = 0; i < messages.size(); i++)
            if (messages.getCompound(i).getString("mid").equals(mid)) return messages.getCompound(i);
        return null;
    }

    static boolean frame(UUID id, byte[] data) {
        Media r = RECORDING.get(id);
        if (r == null || !r.circle) return false;
        if (r.frames.size() < 50) r.frames.add(data);
        return true;
    }

    static void tick(MinecraftServer server) {
        if (++ticks % 4 != 0) return;
        long now = System.currentTimeMillis();
        for (Map.Entry<UUID, Media> entry : new ArrayList<>(RECORDING.entrySet())) {
            Media r = entry.getValue();
            if (now - r.started < (r.circle ? 10_000 : 30_000)) continue;
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null) { RECORDING.remove(entry.getKey()); continue; }
            PhoneData data = PhoneData.get(server);
            String note = finish(p, data);
            data.setDirty();
            send(p, data, note, "");
        }
        PLAYING.entrySet().removeIf(entry -> {
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null || !entry.getValue().hasNext()) return true;
            Net.CHANNEL.send(new Net.VideoDown(entry.getValue().next()), PacketDistributor.PLAYER.with(p));
            return false;
        });
    }

    static void handle(ServerPlayer p, Net.Action m) {
        PhoneData data = PhoneData.get(p.server);
        UUID id = p.getUUID();
        CompoundTag me = data.player(id);
        String a = m.a().trim(), b = m.b().trim(), note = "";
        boolean registered = !me.getString("tgUser").isEmpty();
        long now = System.currentTimeMillis();
        Pending pending = PENDING.get(id);

        if (m.type().equals("tg_sync")) { OPEN.remove(id); cancel(id); }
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
                    if (chat != null && !a.isEmpty()) note = post(p, data, open, a, "", 0, null);
                }
                case "tg_poll" -> {
                    if (chat == null || chat.getString("type").equals("p")) break;
                    ListTag options = new ListTag();
                    for (String option : b.split("\\|"))
                        if (!option.isBlank() && options.size() < 5) options.add(StringTag.valueOf(option.trim()));
                    if (a.isEmpty() || options.size() < 2) { note = "Нужен вопрос и минимум 2 ответа"; break; }
                    CompoundTag poll = new CompoundTag();
                    poll.put("options", options);
                    poll.put("votes", new CompoundTag());
                    note = post(p, data, open, "Опрос: " + a, "", 0, poll);
                }
                case "tg_vote" -> {
                    if (chat == null || !b.matches("[0-4]")) break;
                    ListTag messages = chat.getList("messages", Tag.TAG_COMPOUND);
                    for (int i = 0; i < messages.size(); i++) {
                        CompoundTag msg = messages.getCompound(i);
                        if (!msg.getString("mid").equals(a) || !msg.contains("poll")) continue;
                        CompoundTag poll = msg.getCompound("poll");
                        int choice = Integer.parseInt(b);
                        if (choice < poll.getList("options", Tag.TAG_STRING).size())
                            poll.getCompound("votes").putInt(id.toString(), choice);
                    }
                    for (String member : chat.getCompound("members").getAllKeys()) {
                        UUID other = UUID.fromString(member);
                        if (!other.equals(id)) push(p, data, other, "");
                    }
                }
                case "tg_rec" -> {
                    if (chat == null) break;
                    boolean circle = a.equals("c");
                    if (!circle && Voice.HOOK[0] == null) { note = "Нужен Simple Voice Chat"; break; }
                    Media r = new Media(circle);
                    r.chat = open;
                    RECORDING.put(id, r);
                }
                case "tg_cancel" -> RECORDING.remove(id);
                case "tg_stop" -> note = finish(p, data);
                case "tg_photo" -> { if (chat != null) PHOTO.put(id, open); }
                case "tg_view", "tg_print" -> {
                    if (chat == null) break;
                    if (m.type().equals("tg_print") && !Printer.has(p)) { note = "Нужен принтер в инвентаре"; break; }
                    if (a.equals("link")) {
                        if (chat.getString("owner").equals(id.toString()) && chat.getString("type").equals("c")) {
                            Printer.code(p, chat.getString("link"), chat.getString("title"));
                            note = "Напечатано";
                        }
                        break;
                    }
                    CompoundTag msg = message(chat, a);
                    if (msg == null || msg.getByteArray("photo").length != Net.FRAME) break;
                    if (m.type().equals("tg_view"))
                        Net.CHANNEL.send(new Net.VideoDown(msg.getByteArray("photo")), PacketDistributor.PLAYER.with(p));
                    else {
                        Printer.photo(p, msg.getByteArray("photo"));
                        note = "Напечатано";
                    }
                }
                case "tg_edit" -> {
                    if (chat == null || b.isEmpty()) break;
                    CompoundTag msg = message(chat, a);
                    if (msg == null || !msg.getString("sender").equals(id.toString()) || msg.contains("poll")
                            || msg.contains("photo") || !msg.getString("media").isEmpty()) break;
                    msg.putString("text", b);
                    msg.putBoolean("edited", true);
                    for (String member : chat.getCompound("members").getAllKeys()) {
                        UUID other = UUID.fromString(member);
                        if (!other.equals(id)) push(p, data, other, "");
                    }
                }
                case "tg_join" -> {
                    String link = a.startsWith("tg/") ? a.substring(3) : a;
                    note = "Канал по ссылке не найден";
                    for (String key : data.chats.getAllKeys()) {
                        CompoundTag c = data.chats.getCompound(key);
                        if (link.isEmpty() || !c.getString("link").equals(link)) continue;
                        c.getCompound("members").putBoolean(id.toString(), true);
                        OPEN.put(id, key);
                        note = "";
                    }
                }
                case "tg_play" -> {
                    Media r = MEDIA.get(a);
                    if (r == null) note = "Запись удалена после перезапуска";
                    else if (member(data, r.chat, id)) {
                        if (r.circle) PLAYING.put(id, r.frames.iterator());
                        if (Voice.HOOK[0] != null) Voice.HOOK[0].play(p, r.audio);
                        else if (!r.circle) note = "Нужен Simple Voice Chat";
                    }
                }
                default -> {}
            }
        }
        data.setDirty();
        send(p, data, note, "");
    }

    private static String finish(ServerPlayer p, PhoneData data) {
        Media r = RECORDING.remove(p.getUUID());
        if (r == null || !member(data, r.chat, p.getUUID())) return "";
        if (r.circle ? r.frames.isEmpty() : r.audio.isEmpty()) return "Ничего не записалось";
        String key = UUID.randomUUID().toString();
        MEDIA.put(key, r);
        if (MEDIA.size() > 40) MEDIA.remove(MEDIA.keySet().iterator().next());
        long seconds = Math.max(1, Math.round((System.currentTimeMillis() - r.started) / 1000.0));
        seconds = Math.min(seconds, r.circle ? 10 : 30);
        return post(p, data, r.chat, r.circle ? "(o) Кружок" : "> Голосовое", key, (int) seconds, null);
    }

    private static String post(ServerPlayer p, PhoneData data, String key, String text, String media,
                               int seconds, CompoundTag poll) {
        UUID id = p.getUUID();
        CompoundTag chat = data.chats.getCompound(key);
        if (chat.getString("type").equals("c") && !chat.getString("owner").equals(id.toString()))
            return "В канал пишет только автор";
        String name = data.player(id).getString("tgName");
        ListTag messages = chat.getList("messages", Tag.TAG_COMPOUND);
        CompoundTag msg = new CompoundTag();
        msg.putString("from", name);
        msg.putString("sender", id.toString());
        msg.putString("text", text);
        msg.putString("media", media);
        msg.putInt("seconds", seconds);
        msg.putString("mid", UUID.randomUUID().toString());
        if (poll != null) msg.put("poll", poll);
        msg.putLong("time", System.currentTimeMillis());
        messages.add(msg);
        while (messages.size() > 100) messages.remove(0);
        chat.put("messages", messages);
        chat.putLong("updated", System.currentTimeMillis());
        for (String member : chat.getCompound("members").getAllKeys()) {
            UUID other = UUID.fromString(member);
            if (!other.equals(id)) push(p, data, other, key.equals(OPEN.get(other)) ? "" : name + ": " + text);
        }
        return "";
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
        Media recording = RECORDING.get(id);
        tg.putString("recording", recording == null ? "" : recording.circle ? "c" : "v");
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
            for (int i = Math.max(0, all.size() - 30); i < all.size(); i++) {
                CompoundTag msg = all.getCompound(i).copy();
                msg.putBoolean("mine", msg.getString("sender").equals(id.toString()));
                msg.remove("sender");
                if (msg.contains("photo")) {
                    msg.remove("photo");
                    msg.putBoolean("isPhoto", true);
                }
                if (msg.contains("poll")) {
                    CompoundTag poll = msg.getCompound("poll"), votes = poll.getCompound("votes");
                    int[] counts = new int[5];
                    for (String voter : votes.getAllKeys()) counts[votes.getInt(voter)]++;
                    poll.putIntArray("counts", counts);
                    poll.putInt("mine", votes.contains(id.toString()) ? votes.getInt(id.toString()) : -1);
                    poll.remove("votes");
                }
                last.add(msg);
            }
            tg.putString("open", open);
            if (chat.getString("type").equals("c") && chat.getString("link").isEmpty()) {
                chat.putString("link", UUID.randomUUID().toString().substring(0, 8));
                data.setDirty();
            }
            tg.putString("link", chat.getString("link"));
            tg.putBoolean("owner", chat.getString("owner").equals(id.toString()));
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
