package com.example.mobilephone;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.network.PacketDistributor;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;

/** Короткие видео: данные в мире, кадры в папке <мир>/phonetok. */
final class TikTok {
    private static final int MAX_FRAMES = 150; // около 30 секунд

    private static final class Play {
        byte[] video;
        int at;
    }

    private static final class View {
        String mode = "feed";
        int index;
    }

    private static final Map<UUID, List<byte[]>> DRAFT = new HashMap<>();
    private static final Set<UUID> RECORDING = new HashSet<>();
    private static final Map<UUID, Play> PLAYING = new HashMap<>();
    private static final Map<UUID, View> VIEWS = new HashMap<>();
    private static int ticks;

    static void reset() { DRAFT.clear(); RECORDING.clear(); PLAYING.clear(); VIEWS.clear(); }

    static void cancel(UUID id) { DRAFT.remove(id); RECORDING.remove(id); PLAYING.remove(id); }

    static boolean frame(UUID id, byte[] data) {
        if (!RECORDING.contains(id)) return false;
        List<byte[]> draft = DRAFT.get(id);
        if (draft.size() < MAX_FRAMES) draft.add(data);
        return true;
    }

    static void tick(MinecraftServer server) {
        if (++ticks % 4 != 0) return;
        PLAYING.entrySet().removeIf(entry -> {
            ServerPlayer p = server.getPlayerList().getPlayer(entry.getKey());
            if (p == null) return true;
            Play play = entry.getValue();
            if (play.at >= play.video.length) play.at = 0;
            byte[] frame = Arrays.copyOfRange(play.video, play.at, play.at + Net.FRAME);
            play.at += Net.FRAME;
            Net.CHANNEL.send(new Net.VideoDown(frame), PacketDistributor.PLAYER.with(p));
            return false;
        });
    }

    private static Path file(MinecraftServer server, String id) {
        return server.getWorldPath(LevelResource.ROOT).resolve("phonetok").resolve(id + ".bin");
    }

    static void handle(ServerPlayer p, Net.Action m) {
        PhoneData data = PhoneData.get(p.server);
        UUID id = p.getUUID();
        CompoundTag me = data.player(id);
        ListTag videos = data.tok.getList("videos", Tag.TAG_COMPOUND);
        View view = VIEWS.computeIfAbsent(id, k -> new View());
        String a = m.a().trim(), note = "";
        boolean account = !me.getString("ttName").isEmpty();
        boolean reload = false;

        switch (m.type()) {
            case "tt_close" -> { cancel(id); return; }
            case "tt_sync" -> reload = true;
            case "tt_mode" -> { view.mode = a; view.index = 0; reload = true; }
            case "tt_move" -> { view.index += a.equals("-1") ? -1 : 1; reload = true; }
            case "tt_register" -> {
                if (a.length() < 3 || a.length() > 16) note = "Имя: от 3 до 16 символов";
                else {
                    for (String key : data.players().getAllKeys())
                        if (data.players().getCompound(key).getString("ttName").equalsIgnoreCase(a)) note = "Имя занято";
                    if (note.isEmpty()) me.putString("ttName", a);
                }
            }
            case "tt_rec" -> {
                if (!account) note = "Сначала создайте аккаунт";
                else {
                    PLAYING.remove(id);
                    DRAFT.put(id, new ArrayList<>());
                    RECORDING.add(id);
                }
            }
            case "tt_stop" -> RECORDING.remove(id);
            case "tt_cancel" -> { cancel(id); reload = true; }
            case "tt_publish" -> {
                List<byte[]> draft = DRAFT.get(id);
                if (!account || draft == null || draft.isEmpty()) note = "Сначала запишите видео";
                else if (videos.size() >= 200) note = "Лента заполнена";
                else {
                    String key = UUID.randomUUID().toString();
                    byte[] all = new byte[draft.size() * Net.FRAME];
                    for (int i = 0; i < draft.size(); i++)
                        System.arraycopy(draft.get(i), 0, all, i * Net.FRAME, Net.FRAME);
                    try {
                        Files.createDirectories(file(p.server, key).getParent());
                        Files.write(file(p.server, key), all);
                        CompoundTag video = new CompoundTag();
                        video.putString("id", key);
                        video.putString("author", id.toString());
                        video.putString("title", a);
                        video.put("likes", new CompoundTag());
                        videos.add(0, video);
                        data.tok.put("videos", videos);
                        cancel(id);
                        view.mode = "feed";
                        view.index = 0;
                        reload = true;
                        note = "Опубликовано";
                    } catch (IOException e) {
                        note = "Не удалось сохранить видео";
                    }
                }
            }
            case "tt_like", "tt_sub" -> {
                if (!account) { note = "Сначала создайте аккаунт"; break; }
                for (int i = 0; i < videos.size(); i++) {
                    CompoundTag video = videos.getCompound(i);
                    if (!video.getString("id").equals(a)) continue;
                    CompoundTag set = m.type().equals("tt_like") ? video.getCompound("likes") : me.getCompound("ttSubs");
                    String key = m.type().equals("tt_like") ? id.toString() : video.getString("author");
                    if (set.contains(key)) set.remove(key);
                    else if (!(m.type().equals("tt_sub") && key.equals(id.toString()))) set.putBoolean(key, true);
                    if (m.type().equals("tt_sub")) me.put("ttSubs", set);
                }
            }
            default -> {}
        }
        data.setDirty();

        List<CompoundTag> shown = new ArrayList<>();
        for (int i = 0; i < videos.size(); i++) {
            CompoundTag video = videos.getCompound(i);
            boolean fits = view.mode.equals("liked") ? video.getCompound("likes").contains(id.toString())
                    : !view.mode.equals("subs") || me.getCompound("ttSubs").contains(video.getString("author"));
            if (fits) shown.add(video);
        }
        view.index = shown.isEmpty() ? 0 : Math.floorMod(view.index, shown.size());

        CompoundTag tt = new CompoundTag(), root = new CompoundTag();
        tt.putString("name", me.getString("ttName"));
        tt.putString("note", note);
        tt.putString("mode", view.mode);
        tt.putBoolean("recording", RECORDING.contains(id));
        tt.putBoolean("draft", DRAFT.containsKey(id));
        if (!shown.isEmpty()) {
            CompoundTag video = shown.get(view.index);
            String author = video.getString("author");
            tt.putString("id", video.getString("id"));
            tt.putString("title", video.getString("title"));
            tt.putString("author", data.player(UUID.fromString(author)).getString("ttName"));
            tt.putInt("likes", video.getCompound("likes").getAllKeys().size());
            tt.putBoolean("liked", video.getCompound("likes").contains(id.toString()));
            tt.putBoolean("subscribed", me.getCompound("ttSubs").contains(author));
            if (reload) {
                try {
                    Play play = new Play();
                    play.video = Files.readAllBytes(file(p.server, video.getString("id")));
                    if (play.video.length >= Net.FRAME && play.video.length % Net.FRAME == 0) PLAYING.put(id, play);
                } catch (IOException e) {
                    PLAYING.remove(id);
                }
            }
        } else if (reload) PLAYING.remove(id);
        root.put("tt", tt);
        Net.CHANNEL.send(new Net.Sync(root), PacketDistributor.PLAYER.with(p));
    }
}
